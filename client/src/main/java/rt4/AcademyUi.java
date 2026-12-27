package rt4;

/**
 * academy: resizable mode (top level 746) without its see-through panels, as OSRS draws them by default: the chat box
 * keeps fixed mode's parchment (752:1 shows sprite 1017, not 1247 or a dialogue's 1204), the side panel's background (sprite 1131) is
 * drawn without its alpha, and chat text and its scrollbar take fixed mode's colours and sprites, which the parchment
 * was made for.
 */
public final class AcademyUi {
	private static final int RESIZABLE = 746, CHAT = 137, CHAT_FRAME = 752;
	private static final int CHAT_BG = 1, CHAT_BG_FIXED = 1017, SIDE_BG = 1131;
	// the see-through chat's scrollbar sprites -> the standard ones (track, thumb top/middle/bottom, arrows)
	private static final int[][] CHAT_SCROLLBAR = {{883, 792}, {881, 790}, {802, 789}, {882, 791}, {641, 773}, {642, 788}};
	// resizable chat colour -> fixed chat colour, for a text's own colour and its <col=...> tags
	private static final int[][] CHAT_COLOURS = {{0xffffff, 0x000000}, {0x7fa9ff, 0x0000ff}, {0xff5256, 0x800000}, {0xff78d9, 0x800080}}; // plain, public, clan, private
	// the bright colours of the game's own messages -> the same, dark, for <col=...> tags only (the tabs under the box are black): greens, yellow, oranges, cyan
	private static final int[][] MESSAGE_COLOURS = {{0x66ff33, 0x006000}, {0x00ff00, 0x006000}, {0xffff00, 0x6b4e00}, {0xff6600, 0x8c3700}, {0xff9040, 0x8c3700}, {0x00ffff, 0x005a78}};
	// both tables' tags, made once: every line of the chat is read each frame
	private static final String[][] CHAT_TAGS = new String[CHAT_COLOURS.length + MESSAGE_COLOURS.length][];
	static {
		int n = 0;
		for (int[][] table : new int[][][] {CHAT_COLOURS, MESSAGE_COLOURS}) {
			for (int[] pair : table) {
				CHAT_TAGS[n++] = new String[] {String.format("<col=%06x>", pair[0]), String.format("<col=%06x>", pair[1])};
			}
		}
	}

	/**
	 * Called when an interface's components are decoded. The character design window (771) stands on a black box the
	 * size of fixed mode's game view (771:1), which hid the game behind it there; in a resizable window it is a black
	 * frame around the window, so it goes.
	 */
	public static void loaded(int id) {
		Component[] design = id == 771 ? InterfaceList.components[id] : null;
		if (design != null && design.length > 1 && design[1] != null && design[1].type == 3) {
			design[1].hidden = true;
		}
	}

	/** All Settings: resizable mode's chat box and side panel solid. */
	public static boolean opaque = true;

	private static final int DESIGN = 771, MOUSE_PAGE = 22, MOUSE_NEXT = 46;
	private static int nextPressedAt = -1000;

	/**
	 * The phone: the character design's first page asks about the mouse's buttons, which a phone has none of.
	 * While it shows, its Next is pressed as a tap would press it (its script turns to the gender
	 * page; the world keeps the 2-button default), so the page never stays up, Back to it included.
	 */
	private static void skipMousePage() {
		Component[] design = AcademyPhone.on ? InterfaceList.components[DESIGN] : null;
		if (design == null || design.length <= MOUSE_NEXT || design[MOUSE_PAGE] == null || design[MOUSE_NEXT] == null || design[MOUSE_PAGE].hidden
			|| client.loop - nextPressedAt < 25) {
			return;
		}
		if (designOpen()) {
			nextPressedAt = client.loop;
			ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, DESIGN << 16 | MOUSE_NEXT);
		}
	}

	/** Whether the character design window is up. */
	static boolean designOpen() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == DESIGN) {
				return true;
			}
		}
		return false;
	}

	/** Every frame, before the interfaces are drawn. */
	public static void update() {
		skipMousePage();
		if (InterfaceList.topLevelInterface != RESIZABLE || !opaque) {
			return;
		}
		Component[] frame = InterfaceList.components[CHAT_FRAME];
		// fixed mode's parchment whatever see-through background the scripts pick (1247 chat, 1204 dialogues, ...)
		if (frame != null && frame.length > CHAT_BG && frame[CHAT_BG] != null && frame[CHAT_BG].spriteId != CHAT_BG_FIXED && frame[CHAT_BG].spriteId != -1) {
			frame[CHAT_BG].spriteId = CHAT_BG_FIXED;
		}
		Component[] chat = InterfaceList.components[CHAT];
		if (chat != null) {
			for (Component layer : chat) {
				if (layer != null && layer.createdComponents != null) {
					for (Component c : layer.createdComponents) {
						for (int[] pair : CHAT_SCROLLBAR) {
							if (c != null && c.spriteId == pair[0]) {
								c.spriteId = pair[1];
								c.hasAlpha = false; // the see-through one's, by which HD drew these faint
							}
						}
					}
				}
			}
		}
		Component[] top = InterfaceList.components[RESIZABLE];
		if (top != null) {
			for (Component c : top) {
				if (c != null && c.spriteId == SIDE_BG) {
					c.hasAlpha = false;
				}
			}
		}
	}

	/** A text in the chat box while resizable: drawn in fixed mode's colours, without the shadow. */
	public static boolean opaqueChat(Component component) {
		int group = component.id >>> 16;
		if (AcademyPhone.clearChat) {
			return false; // the phone's chat lines over the scene: 530's own light, shadowed text
		}
		return opaque && InterfaceList.topLevelInterface == RESIZABLE && (group == CHAT || group == CHAT_FRAME);
	}

	public static int chatColour(int colour) {
		for (int[] pair : CHAT_COLOURS) {
			if (pair[0] == colour) {
				return pair[1];
			}
		}
		return colour;
	}

	public static JagString chatText(JagString text) {
		String s = text.toString();
		if (!s.contains("<col=")) {
			return text;
		}
		String out = s;
		for (String[] tag : CHAT_TAGS) {
			out = out.replace(tag[0], tag[1]);
		}
		return out.equals(s) ? text : JagString.of(out);
	}

	private AcademyUi() {
	}
}
