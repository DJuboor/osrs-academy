package rt4;

import java.awt.Rectangle;

/**
 * academy: the widgets a RuneLite overlay can keep its place relative to (OverlayOrigin's SIDEPANEL, CHATBOX, MINIMAP), as
 * 530's resizable window (746) lays them out: the side panel (746:73), the chat box (the slot 752 is opened in) and the
 * minimap layer (746:7). Null when the window is another (fixed mode) or the part is hidden.
 */
public final class AcademyOverlayOrigins {
	private static final int RESIZABLE = 746, MINIMAP = 7, SIDE_PANEL = 73, CHAT = 752;

	public static Rectangle sidePanel() {
		return bounds(RESIZABLE << 16 | SIDE_PANEL);
	}

	public static Rectangle minimap() {
		return bounds(RESIZABLE << 16 | MINIMAP);
	}

	public static Rectangle chat() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == CHAT) {
				return bounds((int) p.key);
			}
		}
		return null;
	}

	private static Rectangle bounds(int componentId) {
		if (InterfaceList.topLevelInterface != RESIZABLE) {
			return null;
		}
		Rectangle r = AcademyRuneLite.rl.getComponentBounds(componentId);
		return r == null || r.isEmpty() ? null : r;
	}

	private AcademyOverlayOrigins() {
	}
}
