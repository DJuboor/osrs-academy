package rt4;

/**
 * academy: Tirannwn Teleport in the standard book (192), in Tele-other Lumbridge's place: its button (54) and level (74), so
 * it keeps that cell in every sort order. As AcademyBarrowsTeleport does, the button is Trollheim Teleport's from the cache
 * (44), decoded again as component 54, so it casts on yourself with no target (Tele-other's button waited for a player
 * and sent nothing); its spell script (6) is told the new icons (sprites/osrs 90001 and 90002, an elven crystal), level,
 * name, text and runes. The world casts it from button 54 (the server's ModernListeners, Modern.TIRANNWN_TELEPORT).
 */
public final class AcademyTirannwnTeleport {
	static final int BOOK = 192, BUTTON = 54, TROLLHEIM = 44;
	static final int X = 157, Y = 179;
	static final int ACTIVE = SpriteLoader.OSRS_BASE + 90001, INACTIVE = SpriteLoader.OSRS_BASE + 90002;
	private static final int LAW = 563, EARTH = 557, WATER = 555;

	public static void loaded(int id) {
		Component[] all = InterfaceList.components[id];
		if (id != BOOK || all == null || all.length <= BUTTON || all[BUTTON] == null) {
			return;
		}
		byte[] data = InterfaceList.interfaceProvider.fetchFile(id, TROLLHEIM);
		if (data == null || data[0] != -1) {
			return;
		}
		Component old = all[BUTTON];
		Component c = new Component();
		c.id = id << 16 | BUTTON;
		c.decodeIf3(new Buffer(data));
		// the book's layout script leaves this rebuilt button where it is: put it in Tele-other Lumbridge's cell of the
		// level order (after Charge Water Orb's, before Earth Wave's)
		c.baseX = c.x = X;
		c.baseY = c.y = Y;
		c.spriteId = INACTIVE;
		if (c.onLoad == null || c.onLoad.length < 16) {
			return;
		}
		Object[] s = c.onLoad.clone();
		s[3] = ACTIVE;
		s[4] = INACTIVE;
		s[5] = 74;
		s[6] = JagString.of("Tirannwn Teleport");
		s[7] = JagString.of("Teleports you to Lletya, in Tirannwn");
		Object[] runes = {LAW, 2, EARTH, 2, WATER, 2, -1, 0};
		System.arraycopy(runes, 0, s, 8, runes.length);
		c.onLoad = s;
		all[BUTTON] = c;
	}

	private AcademyTirannwnTeleport() {
	}
}
