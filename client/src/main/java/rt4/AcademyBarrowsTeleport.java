package rt4;

/**
 * academy: OSRS's Barrows Teleport (an Arceuus spell there) in the Ancient Magicks book (193), one spell after 530's. It is
 * Ghorrock Teleport's button from the cache, decoded again as a new component, with OSRS's icons (sprites/osrs 1262 and
 * 1287), level, name and runes in its spell script (6), so the book's own tooltip, castable look and the spell filters
 * take it as any other spell. Its component is the cache's count (38), the button the world casts it from
 * (AncientTeleportPlugin.BARROWS_BUTTON).
 *
 * It sits at its level, 83, in the book's order. 530's layout script (2059) places the 29 spells itself on the grid of
 * the book's struct (505): from 19,19, 4 columns 42 apart (params 657 + 658), rows 28 apart (656 + 659), the sort
 * order's lists (struct param 662, enum 2163 by varbit 5823) running on in one flow: by level (enum 2185), combat then
 * teleports (2186, 2187), or teleports then combat. Carrallangar Teleport (84) is the spell after 83 in the level list
 * (after Ice Blitz, 82) and in the teleports' (after Dareeyak, 78), so Barrows Teleport takes its cell in every order,
 * and it and every spell after it move one cell on. The script doesn't know this component, so the spell filters
 * (AcademySpellFilter.apply) ask [place] for the places, every frame, and spread them when they hide some.
 */
public final class AcademyBarrowsTeleport {
	static final int BOOK = 193, GHORROCK = 27, BUTTON = 38, CARRALLANGAR = 25;
	static final int X0 = 19, Y0 = 19, DX = 42, DY = 28, COLUMNS = 4, SPELLS = 29;
	/** Where it goes before the layout script has run: the cell after 530's 29 spells. */
	static final int X = X0 + SPELLS % COLUMNS * DX, Y = Y0 + SPELLS / COLUMNS * DY;
	static final int ACTIVE = SpriteLoader.OSRS_BASE + 1262, INACTIVE = SpriteLoader.OSRS_BASE + 1287;
	private static final int BLOOD = 565, LAW = 563, SOUL = 566;

	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != BOOK || old == null || old.length != BUTTON) {
			return;
		}
		byte[] data = InterfaceList.interfaceProvider.fetchFile(id, GHORROCK);
		if (data == null || data[0] != -1) {
			return;
		}
		Component c = new Component();
		c.id = id << 16 | BUTTON;
		c.decodeIf3(new Buffer(data));
		c.baseX = c.x = X;
		c.baseY = c.y = Y;
		c.spriteId = INACTIVE;
		c.onLoad = script(c.onLoad);
		Component[] all = java.util.Arrays.copyOf(old, BUTTON + 1);
		all[BUTTON] = c;
		InterfaceList.components[id] = all;
	}

	/**
	 * The component drawn k-th of [all]: in the book, the added spell right after Ghorrock Teleport, whose button it is, so
	 * the book's later layers (the spell tooltip's among them) draw over it as over every spell; else the k-th.
	 */
	static int drawIndex(Component[] all, int k) {
		if (k <= GHORROCK || all.length != BUTTON + 1 || InterfaceList.components[BOOK] != all) {
			return k;
		}
		return k == GHORROCK + 1 ? BUTTON : k - 1;
	}

	/** The grid's next cell after [last], the place (x, y) of the book's last spell: on along its row, else the next row's first. */
	static int[] after(int[] last) {
		return (last[0] - X0) / DX + 1 < COLUMNS ? new int[] {last[0] + DX, last[1]} : new int[] {X0, last[1] + DY};
	}

	/**
	 * In [naturals], the book's places by spell ([book] its spells): Barrows Teleport's set to Carrallangar Teleport's,
	 * and Carrallangar's and every later spell's, in the book's order (top to bottom, then left to right), one cell on.
	 * Without Carrallangar, Barrows Teleport takes the cell after the last spell.
	 */
	static void place(AcademySpellFilter.Spell[] book, int[][] naturals) {
		int mine = -1, next = -1;
		int[] last = null;
		for (int i = 0; i < book.length; i++) {
			if (book[i].index == BUTTON) {
				mine = i;
				continue;
			}
			if (book[i].index == CARRALLANGAR) {
				next = i;
			}
			if (last == null || AcademySpellFilter.compare(naturals[i], last) > 0) {
				last = naturals[i];
			}
		}
		if (mine < 0 || last == null) {
			return;
		}
		if (next < 0) {
			naturals[mine] = after(last);
			return;
		}
		int[] at = naturals[next];
		for (int i = 0; i < book.length; i++) {
			if (i != mine && AcademySpellFilter.compare(naturals[i], at) >= 0) {
				naturals[i] = after(naturals[i]); // a new array: naturals' own are 530's places, kept
			}
		}
		naturals[mine] = at;
	}

	/** Ghorrock's spell script with Barrows Teleport's sprites, level, name, line and runes; its hooks kept. */
	static Object[] script(Object[] ghorrock) {
		Object[] s = ghorrock.clone();
		s[3] = ACTIVE;
		s[4] = INACTIVE;
		s[5] = 83;
		s[6] = JagString.of("Barrows Teleport");
		s[7] = JagString.of("Teleports you to the Barrows");
		Object[] runes = {LAW, 2, SOUL, 2, BLOOD, 1, -1, 0};
		System.arraycopy(runes, 0, s, 8, runes.length);
		return s;
	}

	private AcademyBarrowsTeleport() {
	}
}
