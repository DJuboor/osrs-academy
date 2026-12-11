package rt4;

/**
 * academy: the skills tab's Total level in a black bar, as OSRS's. The tab is 2010's (601's interface 320, with
 * Dungeoneering): its 25 cells stand in 9 rows of 3 that fit the tab's height, so it has no scrollbar, and the total
 * sits in the last row's two free cells, beside Dungeoneering, as in OSRS, where it takes the grid's last cell. The
 * total's text (201) becomes the black bar and a copy of it, with its hook, is added after it (203) to draw on the bar.
 */
public final class AcademySkills {
	private static final int STATS = 320, TOTAL = 201, COMPONENTS = 203;
	static final int TEXT = COMPONENTS; // the Total level's text, on the bar
	static final int LAST_ROW = 5 + 8 * 28; // the ninth row's top: 601's rows from 5 at a 28 px pitch

	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != STATS || old == null || old.length != COMPONENTS) {
			return;
		}
		Component text = new Component();
		text.id = id << 16 | TEXT;
		byte[] data = InterfaceList.interfaceProvider == null ? null : InterfaceList.interfaceProvider.fetchFile(id, TOTAL);
		if (data != null && data[0] == -1) {
			text.decodeIf3(new Buffer(data)); // the total's own place, text, font, colour and hook
		} else { // no cache (the unit test): its place and hook
			text.type = 4;
			text.baseX = text.x = old[TOTAL].baseX;
			text.baseY = text.y = old[TOTAL].baseY;
			text.baseWidth = text.width = old[TOTAL].baseWidth;
			text.baseHeight = text.height = old[TOTAL].baseHeight;
			text.onStatTransmit = old[TOTAL].onStatTransmit;
		}
		Component[] all = java.util.Arrays.copyOf(old, COMPONENTS + 1);
		all[TEXT] = text;
		InterfaceList.components[id] = all;
		Component bar = all[TOTAL];
		bar.type = 3;
		bar.filled = true;
		bar.color = 0;
		bar.alpha = 0;
		bar.onStatTransmit = null;
		bar.text = Component.EMPTY_STRING;
		for (Component c : new Component[] {bar, text}) {
			c.baseY = c.y = LAST_ROW; // level with Dungeoneering's cell (601's text stood 2 px lower)
		}
		text.halign = 1; // centred, as OSRS's
	}

	private AcademySkills() {
	}
}
