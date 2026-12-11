package rt4;

/**
 * academy: 530's barrows overlay (interface 24) while RuneLite's Barrows Brothers is on. OSRS's overlay put the brothers
 * and "Kill Count" at the bottom right of the fixed game view, and RuneLite hides it there for its own panel (the
 * brothers and the reward potential, at the top left, movable as every overlay). 530's has only the kill count (24:0),
 * which in resizable mode (746) lands left of the side panel under the Status Bars; so while the plugin is on, its
 * panel shows the kill count and 530's is hidden (each frame, as RuneLite hides OSRS's on BeforeRender). The drain
 * heads (24:1-6) stay.
 */
public final class AcademyBarrowsOverlay {
	static final int OVERLAY = 24, KILL_COUNT = 0;
	/** The Barrows Brothers plugin is on, and its panel shows the kill count. */
	public static volatile boolean panel;

	/** Whether the world has the overlay open (in the crypts and on the mounds). */
	public static boolean open() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == OVERLAY) {
				return true;
			}
		}
		return false;
	}

	/** Every frame, before the interfaces are drawn: 530's kill count hidden while the panel shows it. */
	public static void update() {
		Component[] group = InterfaceList.components == null ? null : InterfaceList.components[OVERLAY];
		Component count = group == null || group.length <= KILL_COUNT ? null : group[KILL_COUNT];
		if (count != null && count.hidden != panel) {
			count.hidden = panel;
			InterfaceList.redraw(count);
		}
	}

	private AcademyBarrowsOverlay() {
	}
}
