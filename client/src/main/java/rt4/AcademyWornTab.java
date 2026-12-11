package rt4;

/**
 * academy: the Worn Equipment tab's buttons (387) in OSRS's row: four 40 px places at 7, 52, 97 and 142 along its foot.
 * 530's Equipment Stats and Items Kept on Death take the first two (each button's stone frame, icon, click and tooltip
 * moved together); OSRS's Call follower (its whistle, 1343) takes the third, a button decoded again from 530's
 * Equipment Stats so it is 530's own kind of button and tooltip, which the world handles as 387:CALL (the server's
 * EquipStats.callFollower). The fourth place is the Toolbelt's (AcademyToolbelt, its components after these four).
 */
public final class AcademyWornTab {
	static final int TAB = 387, OLD = 64;
	/** OSRS's button places along the tab's foot (387:1, 3, 5, 7). */
	static final int[] PLACES = {7, 52, 97, 142};
	static final int TOP = 208, W = 40, H = 39;
	// 530's two buttons: their frames' 9 x 9 pieces, icon layer, click and tooltip, and where each frame starts
	private static final int[] STATS = {23, 24, 25, 26, 27, 29, 30, 36, 37, 38, 44, 45, 46, 47, 48, 49, 53, 55, 62};
	private static final int[] DEATH = {31, 32, 33, 34, 35, 39, 40, 41, 42, 43, 56, 57, 58, 59, 60, 61, 50, 52, 63};
	private static final int STATS_X = 41, DEATH_X = 111, STATS_CLICK = 55, STATS_TIP = 62;
	static final int FRAME = OLD, ICON = OLD + 1, CALL = OLD + 2, TIP = OLD + 3;
	private static final int FACE = 31030, WHISTLE = 1343; // the frame made from OSRS's stone pieces (913-920)

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = id == TAB ? InterfaceList.components[TAB] : null;
		if (old == null || old.length != OLD) {
			return; // not the 387 this was laid out against
		}
		for (int i : STATS) {
			move(old[i], PLACES[0] - STATS_X);
		}
		for (int i : DEATH) {
			move(old[i], PLACES[1] - DEATH_X);
		}
		Component[] all = java.util.Arrays.copyOf(old, OLD + 4);
		int x = PLACES[2];
		Component frame = sprite(FRAME, x, TOP, W, H);
		frame.spriteId = FACE;
		Component icon = sprite(ICON, x + 3, TOP + 3, 32, 32);
		icon.spriteId = SpriteLoader.OSRS_BASE + WHISTLE;
		all[FRAME] = frame;
		all[ICON] = icon;
		all[CALL] = copy(STATS_CLICK, CALL, x);
		all[CALL].option = JagString.of("Call follower");
		all[TIP] = copy(STATS_TIP, TIP, x - 3);
		all[TIP].text = JagString.of("Call follower");
		if (all[CALL] == null || all[TIP] == null) {
			return;
		}
		InterfaceList.components[TAB] = all;
	}

	/** Every frame: the new button's stone frame, made once OSRS's pieces are there. */
	public static void update() {
		AcademyOsrsUi.face(FACE, W, H, s -> AcademyOsrsUi.stoneButton(s, 913, -1));
	}

	private static void move(Component c, int dx) {
		c.baseX = c.x = c.baseX + dx;
	}

	private static Component sprite(int index, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = 5;
		c.id = TAB << 16 | index;
		c.overlayer = -1;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		return c;
	}

	/** 530's component from, decoded again as index, its left at x. */
	private static Component copy(int from, int index, int x) {
		byte[] data = InterfaceList.interfaceProvider.fetchFile(TAB, from);
		if (data == null) {
			return null;
		}
		Component c = new Component();
		c.id = TAB << 16 | index;
		if (data[0] == -1) {
			c.decodeIf3(new Buffer(data));
		} else {
			c.decodeIf1(new Buffer(data));
		}
		c.baseX = c.x = x;
		return c;
	}

	private AcademyWornTab() {
	}
}
