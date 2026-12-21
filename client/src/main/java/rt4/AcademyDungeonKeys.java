package rt4;

/**
 * academy: the party's keys on a Daemonheim floor, the world's interface 1174 (its cache tool's DgMap601.kt, the world's
 * DungeonKeyBag: an icon for each key the party holds, four to a row, the box hidden while none is held). Drawn where
 * the world puts it, it sat at the screen's top left under the phone's buttons and could not be moved,
 * so while the Dungeoneering plugin is on its overlay shows the keys, movable as every overlay, and 1174 is
 * hidden (each frame, as AcademyBarrowsOverlay hides 530's kill count).
 */
public final class AcademyDungeonKeys {
	static final int IFACE = 1174, LAYER = 0, SLOT = 12, SLOTS = 16;
	/** The Dungeoneering plugin is on, and its overlay shows the keys. */
	public static volatile boolean panel;
	/** Whether the player is on a floor, as of this frame: what a plugin reads mid-frame, where [open] would move the list another reader walks. */
	private static volatile boolean onFloor;

	public static boolean onFloor() {
		return onFloor;
	}

	/** Whether the world has the keys open (on a floor). */
	public static boolean open() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == IFACE) {
				return true;
			}
		}
		return false;
	}

	/** The keys the party holds, in the world's order: the item of each slot it shows. */
	public static int[] keys() {
		Component[] group = group();
		if (group == null || group.length < SLOT + SLOTS) {
			return new int[0];
		}
		int[] out = new int[SLOTS];
		int n = 0;
		for (int i = 0; i < SLOTS; i++) {
			Component slot = group[SLOT + i];
			if (slot != null && !slot.hidden && slot.objId > 0) {
				out[n++] = slot.objId;
			}
		}
		return java.util.Arrays.copyOf(out, n);
	}

	/** Every frame, before the interfaces are drawn: 1174 hidden while the overlay shows the keys. */
	public static void update() {
		onFloor = open();
		Component[] group = group();
		Component layer = group == null || group.length <= LAYER ? null : group[LAYER];
		if (layer != null && layer.hidden != panel) {
			layer.hidden = panel;
			InterfaceList.redraw(layer);
		}
	}

	private static Component[] group() {
		return InterfaceList.components == null || InterfaceList.components.length <= IFACE ? null : InterfaceList.components[IFACE];
	}

	private AcademyDungeonKeys() {
	}
}
