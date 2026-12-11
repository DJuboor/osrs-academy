package rt4;

/**
 * academy: OSRS's numbered furniture build menu over 530's (396): each piece's number, 1-7 in level order, on its icon's
 * corner, and that number's key builds it (AcademyChat hands the digits over while the menu is open). A piece the world
 * says can't be built yet (its varp 1485 + n is 0: too high a level or the materials missing) has its number greyed,
 * and its key does nothing.
 *
 * The world (the server's BuildingUtils.openBuildInterface) puts the n-th piece in slot SLOTS[n] of 396's item grid (132),
 * the left column first, and reads a click's slot back the same way; the key sends the click a left click on the icon
 * sends (the grid's first op, MiniMenu's 25).
 */
public final class AcademyBuildMenu {
	static final int IFACE = 396, GRID = 132, VARP_CAN = 1485, PIECES = 7;
	/** The grid slot of the n-th piece (the server's BuildingUtils.BUILD_INDEXES). */
	static final int[] SLOTS = {0, 2, 4, 6, 1, 3, 5};
	private static final int ORANGE = 0xff981f, GREY = 0x808080;

	private static Component[] all;
	private static final Component[] numbers = new Component[PIECES];

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != IFACE || old == null || old.length <= GRID || old[GRID] == null) {
			return;
		}
		AcademyOsrsUi ui = new AcademyOsrsUi(IFACE, old, old.length, PIECES);
		Component grid = old[GRID];
		Component parent = grid.overlayer == -1 ? null : old[grid.overlayer & 0xFFFF];
		int cols = Math.max(1, grid.baseWidth);
		for (int n = 0; n < PIECES; n++) {
			int slot = SLOTS[n], col = slot % cols, row = slot / cols;
			int x = grid.baseX + (grid.invMarginX + 32) * col + (slot < 20 && grid.invOffsetX != null ? grid.invOffsetX[slot] : 0);
			int y = grid.baseY + (grid.invMarginY + 32) * row + (slot < 20 && grid.invOffsetY != null ? grid.invOffsetY[slot] : 0);
			numbers[n] = ui.text(parent, x, y, 12, 12, Sprites.p11FullId, ORANGE, 0);
			numbers[n].valign = 0;
			numbers[n].text = JagString.of(Integer.toString(n + 1));
		}
		all = ui.finish();
	}

	/** Every frame: each number shown for a piece in the menu, greyed while it can't be built. */
	public static void update() {
		if (all == null || InterfaceList.components[IFACE] != all) {
			return;
		}
		Component grid = all[GRID];
		for (int n = 0; n < PIECES; n++) {
			numbers[n].hidden = obj(grid, n) < 0;
			numbers[n].color = buildable(n) ? ORANGE : GREY;
		}
	}

	/** The n-th piece's item in the grid, or -1. */
	private static int obj(Component grid, int n) {
		int slot = SLOTS[n];
		return grid.objTypes == null || slot >= grid.objTypes.length ? -1 : grid.objTypes[slot] - 1;
	}

	private static boolean buildable(int n) {
		return VarpDomain.varp[VARP_CAN + n] != 0;
	}

	/** A digit key's piece (0 for 1) while the menu is open: true if the menu took the key (built or greyed). */
	public static boolean key(int n) {
		if (all == null || n < 0 || n >= PIECES || !isOpen()) {
			return false;
		}
		Component grid = all[GRID];
		int slot = slotFor(n, obj(grid, n), buildable(n));
		if (slot < 0) {
			return true; // nothing there, or greyed: the key does nothing
		}
		Protocol.outboundBuffer.p1isaac(81); // as MiniMenu's OBJ_IN_COMPONENT_ACTION_1
		Protocol.outboundBuffer.p2add(slot);
		Protocol.outboundBuffer.p2(obj(grid, n));
		Protocol.outboundBuffer.imp4(grid.id);
		return true;
	}

	/** The grid slot to click for piece n holding obj, or -1 when there is none or it can't be built. */
	static int slotFor(int n, int obj, boolean buildable) {
		return n < 0 || n >= PIECES || obj < 0 || !buildable ? -1 : SLOTS[n];
	}

	private static boolean isOpen() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == IFACE) {
				return true;
			}
		}
		return false;
	}

	private AcademyBuildMenu() {
	}
}
