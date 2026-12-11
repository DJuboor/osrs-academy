package rt4;

/**
 * academy: the Ancient Curses' prayer book (RuneScape, December 2009), drawn in 530's prayer tab (271) when the world says
 * the player prays from it (the server's content.skill.prayer.AncientCurses: VARP_BOOK bit 0).
 *
 * Built from the RuneScape Wiki's screenshot of the tab as released and RuneScape build 575's own interface 271 (cache
 * 2269, a week after the curses came out): the twenty curses five to a row, icons 37 px apart from 8, 8 and rows
 * 36 px apart; under them the stat adjustment panel (575's components 13-39: the five stat icons, their percentages,
 * the light and dark bands and the dividers) and the "Hide stat adjustments." bar, then the prayer points as the book
 * has them. Sprites are 575's (its curse structs 888-907: param 735 the icon, 736 the dark one shown below the level;
 * 197-202 the stat icons), as PNGs under sprites/academy/curses (ids 32100-32144); the tooltips are its structs' text
 * (param 734), Soul Split's with the fifth the world heals (the wiki: corrected in game on 11 January 2010).
 *
 * The stock prayers' layer (271:3, with Rigor and Augury and their quick-prayer circles) is hidden while the curses
 * show. A curse's click is its icon's op 1, sent to the world as button 99 + 2i (i its place in the book; the glow is
 * the component before it); quick-prayer setup (AcademyQuickPrayers) ticks curses from VARP_QUICK the same way.
 */
public final class AcademyCurses {
	private static final int BOOK = 271;
	private static final int VARP_BOOK = 3600, VARP_ACTIVE = 3601, VARP_ADJUST_A = 3602, VARP_ADJUST_B = 3603, VARP_QUICK = 3604;
	private static final int CURSES = 1, STATS_HIDDEN = 2;

	private static final int STOCK_LAYER = 3, CONTAINER = 2, PIETY = 57, TIP_TEXT = 3, STOCK_TIP_LAYER = 58;
	private static final int BASE = AcademyQuickPrayers.LENGTH; // 97
	private static final int LAYER = BASE, COUNT = 20, GLOWS = BASE + 1, CIRCLES = GLOWS + 2 * COUNT; // glow 98 + 2i, icon 99 + 2i
	private static final int STRIP_TOP = CIRCLES + COUNT, PANEL_LIGHT = STRIP_TOP + 1, PANEL_DARK = PANEL_LIGHT + 1;
	private static final int STAT_ICONS = PANEL_DARK + 1, STAT_TEXTS = STAT_ICONS + 5, LINES = STAT_TEXTS + 5;
	private static final int STRIP_BAR = LINES + 8, BAR = STRIP_BAR + 1, BAR_TEXT = BAR + 1, STRIP_POINTS = BAR_TEXT + 1, TIP_LAYER = STRIP_POINTS + 1, LENGTH = TIP_LAYER + 1;

	private static final int SPRITE_ON = 32100, SPRITE_OFF = 32120, SPRITE_STAT = 32140, GLOW = 155, STRIP = 851;
	private static final int CIRCLE = SpriteLoader.OSRS_BASE + 180, CHOSEN_GREEN = 31020; // as AcademyQuickPrayers'
	private static final int PRAYER = 5;

	private static final String[] NAMES = {"Protect Item", "Sap Warrior", "Sap Ranger", "Sap Mage", "Sap Spirit", "Berserker",
		"Deflect Summoning", "Deflect Magic", "Deflect Missiles", "Deflect Melee", "Leech Attack", "Leech Ranged", "Leech Magic",
		"Leech Defence", "Leech Strength", "Leech Energy", "Leech Special Attack", "Wrath", "Soul Split", "Turmoil"};
	private static final int[] LEVELS = {50, 50, 52, 54, 56, 59, 62, 65, 68, 71, 74, 76, 78, 80, 82, 84, 86, 89, 92, 95};
	private static final String[] TIPS = {
		"Keep 1 extra item if you die",
		"Drains 10% of enemy Attack, Strength and Defence, increasing to 20% over time.",
		"Drains 10% of enemy Ranged and Defence, increasing to 20% over time.",
		"Drains 10% of enemy Magic and Defence, increasing to 20% over time.",
		"Drains enemy special attack energy.",
		"Boosted stats last 15% longer",
		"Reduces damage dealt from Summoning scrolls, prevents the use of a familiar's special attack, and can deflect some of the damage back to the attacker.",
		"Protects against magical attacks and can deflect some of the damage back to the attacker.",
		"Protects against ranged attacks and can deflect some of the damage back to the attacker.",
		"Protects against melee attacks and can deflect some of the damage back to the attacker.",
		"Boosts Attack by 5%, increasing to 10% over time, while draining enemy Attack by 10%, increasing to 25% over time.",
		"Boosts Ranged by 5%, increasing to 10% over time, while draining enemy Ranged by 10%, increasing to 25% over time.",
		"Boosts Magic by 5%, increasing to 10% over time, while draining enemy Magic by 10%, increasing to 25% over time.",
		"Boosts Defence by 5%, increasing to 10% over time, while draining enemy Defence by 10%, increasing to 25% over time.",
		"Boosts Strength by 5%, increasing to 10% over time, while draining enemy Strength by 10%, increasing to 25% over time.",
		"Drains enemy run energy, while increasing your own",
		"Drains enemy special attack energy, while increasing your own",
		"Inflicts damage to nearby<br>targets if you die",
		"1/5 of damage dealt is <br>also removed from <br>opponent's Prayer and added to your Hitpoints",
		"Increases Attack and Defence by 15%, plus 15% of enemy's level, and Strength by 23%, plus 10% of enemy's level."};

	// 575's stat panel, in the tab's own coordinates (its layer 13 sits at y 157)
	private static final int[] STAT_X = {9, 44, 81, 120, 158}, STAT_Y = {178, 179, 178, 179, 178};
	private static final int[] CELL_X = {1, 38, 75, 113, 152};
	private static final int[] LINE_X = {37, 38, 73, 74, 111, 112, 152, 153};

	private static final JagString ACTIVATE = JagString.of("Activate"), DEACTIVATE = JagString.of("Deactivate"), TOGGLE = JagString.of("Toggle");
	private static final JagString HIDE = JagString.of("Hide stat adjustments."), SHOW = JagString.of("Show stat adjustments.");
	private static final JagString[] PERCENT = new JagString[256];

	private static int lastBook = -1, lastActive = -1, lastAdjust = -1, lastQuick = -1, lastState = -1, lastLevel = -1;

	/** Called when an interface is decoded, after AcademyQuickPrayers: the curses' components after its own. */
	public static void loaded(int id) {
		if (id != BOOK) {
			return;
		}
		Component[] old = InterfaceList.components[BOOK];
		if (old == null || old.length != AcademyQuickPrayers.LENGTH) {
			return; // not the book AcademyQuickPrayers laid out
		}
		Component[] all = java.util.Arrays.copyOf(old, LENGTH);
		Component layer = part(all, LAYER, CONTAINER, 0, 0, 1, 190, 260);
		layer.hidden = true;
		for (int i = 0; i < COUNT; i++) {
			int x = 8 + 37 * (i % 5), y = 7 + 36 * (i / 5); // the screenshot's 8, 8 less the layer's 1
			Component glow = part(all, GLOWS + 2 * i, LAYER, 5, x - 2, y - 2, 34, 34);
			glow.spriteId = GLOW;
			Component icon = part(all, GLOWS + 2 * i + 1, LAYER, 5, x, y, 30, 30);
			icon.hidden = false;
			icon.spriteId = SPRITE_OFF + i;
			icon.optionBase = JagString.of("<col=ff9040>" + NAMES[i]);
			icon.ops = new JagString[] {ACTIVATE};
			icon.properties = new ServerActiveProperties(1 << 1, -1);
			if (old[PIETY] != null && old[PIETY].onMouseRepeat != null && old[PIETY].onMouseRepeat.length > TIP_TEXT) { // the book's tooltip, with the curse's text
				icon.onMouseRepeat = toTipLayer(old[PIETY].onMouseRepeat);
				icon.onMouseRepeat[TIP_TEXT] = JagString.of("Level " + LEVELS[i] + "<br>" + NAMES[i] + "<br>" + TIPS[i]);
				icon.onMouseLeave = toTipLayer(old[PIETY].onMouseLeave);
				icon.hasEventHandlers = true;
			}
			Component circle = part(all, CIRCLES + i, LAYER, 5, x + AcademyQuickPrayers.CIRCLE_DX, y + AcademyQuickPrayers.CIRCLE_DY, 36, 36);
			circle.spriteId = CIRCLE;
		}
		// the stat panel: the divider over it, the light band, the dark band under the icons, icons, percents, lines
		sprite(all, STRIP_TOP, 0, 159, 190, 32, STRIP).spriteTiling = true;
		Component light = part(all, PANEL_LIGHT, LAYER, 3, 0, 177, 190, 40);
		light.color = 0xFFFFFF; light.filled = true; light.alpha = 222; light.hidden = false;
		Component dark = part(all, PANEL_DARK, LAYER, 3, 0, 203, 190, 14);
		dark.color = 0x000000; dark.filled = true; dark.alpha = 196; dark.hidden = false;
		for (int k = 0; k < 5; k++) {
			sprite(all, STAT_ICONS + k, STAT_X[k], STAT_Y[k] - 1, 25, 25, SPRITE_STAT + k);
			Component t = part(all, STAT_TEXTS + k, LAYER, 4, CELL_X[k], 202, 39, 20);
			t.font = Sprites.p11FullId; t.color = 0xFF981F; t.halign = 1; t.valign = 1; t.shadowed = true; t.hidden = false;
			t.text = percent(0);
		}
		for (int k = 0; k < 8; k++) {
			Component l = part(all, LINES + k, LAYER, 9, LINE_X[k], 177 + (k % 2), 0, 40);
			l.lineWidth = 1; l.color = k % 2 == 0 ? 0x281D27 : 0x71696C; l.hidden = false;
		}
		// the bar and its divider, the divider over the points
		sprite(all, STRIP_BAR, 0, 203, 190, 32, STRIP).spriteTiling = true;
		Component bar = part(all, BAR, LAYER, 3, 0, 220, 190, 18);
		bar.color = 0x24211D; bar.filled = true; bar.hidden = false;
		Component text = part(all, BAR_TEXT, LAYER, 4, 0, 220, 190, 18);
		text.font = Sprites.p11FullId; text.color = 0xFFCC00; text.halign = 1; text.valign = 1; text.shadowed = true; text.hidden = false;
		text.text = HIDE;
		text.optionBase = JagString.of("");
		text.ops = new JagString[] {HIDE};
		text.properties = new ServerActiveProperties(1 << 1, -1);
		sprite(all, STRIP_POINTS, 0, 224, 190, 32, STRIP).spriteTiling = true;
		// the book's tooltip layer (58) comes before ours and draws under the stat panel: the curses' tooltips go in
		// a copy of it drawn last
		part(all, TIP_LAYER, CONTAINER, 0, 0, 0, 0, 0).hidden = false;
		InterfaceList.components[BOOK] = all;
		lastBook = -1;
	}

	/** The book's tooltip script's args, with its tooltip layer [STOCK_TIP_LAYER] swapped for ours ([TIP_LAYER]). */
	private static Object[] toTipLayer(Object[] args) {
		if (args == null) {
			return null;
		}
		Object[] out = args.clone();
		for (int k = 0; k < out.length; k++) {
			if (out[k] instanceof Integer && (Integer) out[k] == (BOOK << 16 | STOCK_TIP_LAYER)) {
				out[k] = BOOK << 16 | TIP_LAYER;
			}
		}
		return out;
	}

	private static Component sprite(Component[] all, int index, int x, int y, int w, int h, int spriteId) {
		Component c = part(all, index, LAYER, 5, x, y, w, h);
		c.spriteId = spriteId;
		c.hidden = false;
		return c;
	}

	private static Component part(Component[] all, int index, int overlayer, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = BOOK << 16 | index;
		c.overlayer = BOOK << 16 | overlayer;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		c.hidden = true;
		all[index] = c;
		return c;
	}

	private static JagString percent(int p) {
		int i = p + 128;
		if (PERCENT[i] == null) {
			PERCENT[i] = JagString.of((p > 0 ? "+" : "") + p + "%");
		}
		return PERCENT[i];
	}

	/** Every frame: which book shows, each curse's look and op, the stat panel. */
	public static void update() {
		Component[] all = InterfaceList.components[BOOK];
		if (all == null || all.length != LENGTH) {
			return;
		}
		int book = VarpDomain.varp[VARP_BOOK], active = VarpDomain.varp[VARP_ACTIVE], quick = VarpDomain.varp[VARP_QUICK];
		int adjust = VarpDomain.varp[VARP_ADJUST_A] * 31 + VarpDomain.varp[VARP_ADJUST_B];
		int state = VarpDomain.varp[AcademyQuickPrayers.VARP_STATE], level = PlayerSkillXpTable.baseLevels[PRAYER];
		boolean curses = (book & CURSES) != 0;
		if (!curses && lastBook >= 0 && (lastBook & CURSES) == 0) {
			return; // the stock book: nothing of ours shows
		}
		if (book == lastBook && active == lastActive && adjust == lastAdjust && quick == lastQuick && state == lastState && level == lastLevel) {
			return;
		}
		lastBook = book; lastActive = active; lastAdjust = adjust; lastQuick = quick; lastState = state; lastLevel = level;
		boolean setup = (state & AcademyQuickPrayers.HANDLED) != 0 && (state & AcademyQuickPrayers.SETUP) != 0;
		all[STOCK_LAYER].hidden = curses;
		all[LAYER].hidden = !curses;
		for (int i = 0; i < COUNT; i++) {
			boolean on = (active & 1 << i) != 0;
			Component glow = all[GLOWS + 2 * i], icon = all[GLOWS + 2 * i + 1], circle = all[CIRCLES + i];
			glow.hidden = !on || setup;
			icon.spriteId = (level >= LEVELS[i] ? SPRITE_ON : SPRITE_OFF) + i;
			icon.ops[0] = setup ? TOGGLE : on ? DEACTIVATE : ACTIVATE;
			icon.alpha = setup ? 50 : 0;
			circle.hidden = !setup;
			circle.spriteId = (quick & 1 << i) != 0 ? CHOSEN_GREEN : CIRCLE;
		}
		boolean stats = (book & STATS_HIDDEN) == 0 && !setup;
		int[] v = {VarpDomain.varp[VARP_ADJUST_A] & 0xFF, VarpDomain.varp[VARP_ADJUST_A] >> 8 & 0xFF, VarpDomain.varp[VARP_ADJUST_A] >> 16 & 0xFF,
			VarpDomain.varp[VARP_ADJUST_B] & 0xFF, VarpDomain.varp[VARP_ADJUST_B] >> 8 & 0xFF};
		for (int k = 0; k < 5; k++) {
			all[STAT_TEXTS + k].text = percent(v[k] == 0 ? 0 : v[k] - 128); // 0: nothing sent yet
			all[STAT_TEXTS + k].hidden = !stats;
			all[STAT_ICONS + k].hidden = !stats;
		}
		for (int k = 0; k < 8; k++) {
			all[LINES + k].hidden = !stats;
		}
		all[STRIP_TOP].hidden = all[PANEL_LIGHT].hidden = all[PANEL_DARK].hidden = !stats;
		all[STRIP_BAR].hidden = all[BAR].hidden = all[BAR_TEXT].hidden = setup;
		all[STRIP_POINTS].hidden = setup;
		JagString barText = (book & STATS_HIDDEN) == 0 ? HIDE : SHOW;
		all[BAR_TEXT].text = barText;
		all[BAR_TEXT].ops[0] = barText;
		for (int i = STOCK_LAYER; i < LENGTH; i++) {
			if (all[i] != null && (i == STOCK_LAYER || i >= BASE)) {
				InterfaceList.redraw(all[i]);
			}
		}
	}
}
