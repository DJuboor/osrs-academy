package rt4;

/**
 * academy: OSRS's "Resizable - Modern" side panel on 530's resizable window (746), whose tabs are one row of 14 along the
 * bottom edge: two rows of stones in one block in the bottom-right corner, with the panel (746's own, in its steel
 * frame) right above it. The top row is OSRS's (Combat, Stats, Quests, Inventory, Equipment, Prayer, Magic); the
 * bottom row follows OSRS's Clan, Account, Friends, Logout, Settings, Emotes, Music with 530's tabs: Clan Chat, the
 * co-pilot (in Account management's place), Friends, Logout, Options, Emotes, Music. Logout is the academy's: OSRS's
 * door on a button whose click is the top-right X's (746:12), which opens 530's logout panel; while a familiar is out
 * the follower's tab takes its place. A tab the world or a setting hides leaves its stone blank, so the rows line up
 * column by column. The panel is flush with the right edge (RuneLite's Status Bars go left of it, side by side).
 */
public final class AcademySidePanel {
	private static final int RESIZABLE = 746;
	/** 746's tab bar (its stones, buttons and icons layers) and the side panel. */
	private static final int BAR = 24, STONES = 25, BUTTONS = 40, ICONS = 55, PANEL = 73;
	// a tab's stone is its button - 15, its icon its button + 15; the co-pilot (AcademyCopilot's, added after 746's own, so
	// its index depends on what else joins 746: it is found by reference, COPILOT a placeholder) stands on the Ignore
	// list's stone; the Ignore list shares the Friends stone, as OSRS's does (AcademyFriends)
	private static final int STONE_OFFSET = BUTTONS - STONES, ICON_OFFSET = ICONS - BUTTONS;
	private static final int COPILOT_BUTTON = -1, IGNORE_STONE = 35;
	private static final int[] TOP = {41, 42, 43, 44, 45, 46, 47}; // Combat Styles .. Magic Spellbook
	private static final int[] BOTTOM = {51, COPILOT_BUTTON, 49, 48, 52, 53, 54}; // Clan Chat, Co-pilot, Friends, Follower (or Logout), Options, Emotes, Music
	private static final int[] BOTTOM_NO_AI = {51, 49, 48, 52, 53, 54, COPILOT_BUTTON}; // no co-pilot (AcademyAiPlay): its stone, last, shows the Ignore list
	// the phone's grid (AcademyPhone), a row a pair, after OSRS's phone app: Inventory Stats, Equipment Emotes, Prayer Music,
	// Quests Clan Chat, Combat Friends, Magic Co-pilot, Follower (or Logout) Options
	private static final int[] PHONE_LEFT = {44, 45, 46, 43, 41, 47, 48}, PHONE_RIGHT = {42, 53, 54, 51, 49, COPILOT_BUTTON, 52};
	private static final int FOLLOWER = 48, LOG_OUT = 12, LOGOUT_PANEL = 182, TAB_SELECTED = 1030;
	private static final int DOOR = SpriteLoader.OSRS_BASE + 907; // OSRS's logout tab icon
	private static Component logoutButton, logoutIcon;
	static final int STONE_W = 33, STONE_H = 36, W = 7 * STONE_W, H = 2 * STONE_H;

	/** Called when an interface's components are decoded: the Logout tab's button and door join 746's tab layers. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != RESIZABLE || old == null || old.length <= ICONS) {
			return;
		}
		Component[] all = java.util.Arrays.copyOf(old, old.length + 2);
		logoutButton = add(all, old.length, BUTTONS, -1);
		logoutButton.ops = new JagString[] {JagString.of("Logout")};
		logoutButton.properties = new ServerActiveProperties(1 << 1, -1);
		logoutIcon = add(all, old.length + 1, ICONS, DOOR);
		InterfaceList.components[id] = all;
	}

	private static Component add(Component[] all, int index, int layer, int sprite) {
		Component c = new Component();
		c.if3 = true;
		c.type = 5;
		c.id = RESIZABLE << 16 | index;
		c.overlayer = RESIZABLE << 16 | layer;
		c.spriteId = sprite;
		place(c, 0, 0, STONE_W, STONE_H);
		all[index] = c;
		return c;
	}

	/** A menu row is about to run: the Logout tab's click goes as the top-right X's. */
	public static void retarget(int i) {
		if (logoutButton != null && MiniMenu.intArgs2[i] == logoutButton.id) {
			MiniMenu.intArgs2[i] = RESIZABLE << 16 | LOG_OUT;
		}
	}

	/**
	 * Every frame, before the interfaces are drawn: the block in the corner, the tabs on it (746's tab script lays the
	 * bar out again as one row whenever a tab is shown or hidden), and the panel above it.
	 */
	public static void update() {
		if (InterfaceList.topLevelInterface != RESIZABLE) {
			return;
		}
		Component[] all = InterfaceList.components[RESIZABLE];
		if (all == null || all.length <= PANEL || AcademyCopilot.tab == null) {
			return;
		}
		boolean phone = AcademyPhone.on;
		int w = phone ? 2 * STONE_W : W, h = phone ? 7 * STONE_H : H;
		int in = phone ? AcademyPhone.corner : 0; // the phone's glass is round at the corner: the grid keeps clear of it
		corner(all[BAR], in, in, w, h);
		for (int layer : new int[] {STONES, BUTTONS, ICONS}) {
			place(all[layer], 0, 0, w, h);
		}
		int[] bottom = AcademyAiPlay.says(BOTTOM, BOTTOM_NO_AI);
		int logoutX = indexOf(bottom, FOLLOWER) * STONE_W, logoutY = STONE_H; // the follower's column
		if (phone) {
			for (int k = 0; k < PHONE_LEFT.length; k++) {
				cell(all, PHONE_LEFT[k], 0, k * STONE_H);
				cell(all, PHONE_RIGHT[k], STONE_W, k * STONE_H);
			}
			logoutX = 0;
			logoutY = 6 * STONE_H;
		} else {
			row(all, TOP, 0);
			row(all, bottom, STONE_H);
		}
		if (logoutButton != null) { // in the follower's place while no familiar is out, selected while its panel shows
			boolean shown = all[FOLLOWER].hidden;
			logoutButton.hidden = logoutIcon.hidden = !shown;
			logoutButton.spriteId = shown && logoutOpen() ? TAB_SELECTED : -1;
			move(logoutButton, logoutX, logoutY);
			centre(logoutIcon, logoutX, logoutY);
		}
		if (phone) { // the panel beside the grid, on the bottom edge
			corner(all[PANEL], w + in, in, all[PANEL].baseWidth, all[PANEL].baseHeight);
		} else {
			corner(all[PANEL], 0, H, all[PANEL].baseWidth, all[PANEL].baseHeight);
		}
	}

	private static boolean logoutOpen() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == LOGOUT_PANEL) { // the world keeps it open in its slot: it shows while the slot does
				Component slot = InterfaceList.getComponent((int) p.key);
				return slot != null && !slot.hidden;
			}
		}
		return false;
	}

	/**
	 * One row of tabs at y, a stone for each of its seven places, so the rows line up column by column as OSRS's: a tab
	 * the world or a setting hides leaves its stone blank. Each icon is centred on its stone by the pixels it draws.
	 */
	private static void row(Component[] all, int[] tabs, int y) {
		for (int k = 0; k < tabs.length; k++) {
			cell(all, tabs[k], k * STONE_W, y);
		}
	}

	private static int indexOf(int[] tabs, int tab) {
		for (int k = 0; k < tabs.length; k++) {
			if (tabs[k] == tab) {
				return k;
			}
		}
		return -1;
	}

	/** A tab's stone, button and icon at x, y of the block. */
	private static void cell(Component[] all, int b, int x, int y) {
		if (b == COPILOT_BUTTON && !AcademyCopilot.on()) { // the Ignore list's own tab on its stone while the co-pilot's is off
			b = IGNORE_STONE + STONE_OFFSET;
		}
		Component stone = all[b == COPILOT_BUTTON ? IGNORE_STONE : b - STONE_OFFSET];
		stone.hidden = false;
		move(stone, x, y);
		move(b == COPILOT_BUTTON ? AcademyCopilot.tab : all[b], x, y);
		centre(b == COPILOT_BUTTON ? AcademyCopilot.icon : all[b + ICON_OFFSET], x, y);
	}

	/** The icon's drawn pixels (its sprite less the transparent margin) in the middle of the stone at x, y; drawn at its own size, never scaled. */
	private static void centre(Component icon, int x, int y) {
		Sprite s = icon.getSprite(false);
		if (s == null) {
			return;
		}
		icon.baseWidth = icon.width = s.innerWidth;
		icon.baseHeight = icon.height = s.innerHeight;
		move(icon, x + (STONE_W - s.width) / 2 - s.xOffset, y + (STONE_H - s.height) / 2 - s.yOffset);
	}

	private static void move(Component c, int x, int y) {
		c.baseX = c.x = x;
		c.baseY = c.y = y;
	}

	private static void place(Component c, int x, int y, int w, int h) {
		move(c, x, y);
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		c.dynamicWidthValue = c.dynamicHeightValue = 0;
		c.xMode = c.yMode = 0;
	}

	/** At x, y from the window's bottom-right corner (calculatePosition's yMode places x, xMode y). */
	private static void corner(Component c, int x, int y, int w, int h) {
		place(c, x, y, w, h);
		c.xMode = c.yMode = 2;
		InterfaceList.update(c);
	}

	private AcademySidePanel() {
	}
}
