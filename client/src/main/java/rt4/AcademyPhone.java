package rt4;

/**
 * academy: the browser client sets this on a touch screen before the client starts. The layout is then OSRS's own phone app's
 * (the wiki's "Old School RuneScape Mobile - Interface"): the side tabs a grid two wide down the right edge with the
 * open panel beside it (AcademySidePanel); the chat's filter buttons along the top and the chat under them at the top
 * left, its lines over the scene without the parchment (which stays for a dialogue or a prompt, whose text is dark).
 */
public final class AcademyPhone {
	/** -Dacademy.phone=<the housing's width> turns it on in a desktop client too: the test client looks at the phone's layout. */
	public static boolean on = System.getProperty("academy.phone") != null;
	/** The chat is shown without its parchment this frame (AcademyUi.opaqueChat: its text is then 530's light one). */
	public static boolean clearChat;
	/**
	 * The phone's chat button: off hides the chat and its filter buttons, a dialogue in it too; a dialogue or a prompt
	 * that opens after brings the chat back, as OSRS's phone app does.
	 */
	public static volatile boolean chatShown = true;
	/** Hears that the client brought the chat back (the strip's button then shows it on): set by the page. */
	public static volatile Runnable chatChanged;
	/** The phone's own report sheet: what the Report a bug key and ::bug open there (the desktop's is a side panel). */
	public static volatile Runnable report;
	// what the chat last showed besides its lines (the interfaces in it, a prompt): a new one brings the chat back
	private static long chatHolds;
	/** The camera housing's width in game pixels: the scene runs under it, the chat and the login's button start past it. */
	public static int insetLeft = Integer.getInteger("academy.phone", 0);
	// where RuneLite's corner overlays may go (OverlayManager): past the chat while it shows, left of the orbs and of
	// the side tabs with their open panel
	private static int chatRight, chatBottom, sideLeft = -1;
	// the chat while it lies over a window (a prompt or a dialogue with the bank open): drawn over the window's items,
	// which RuneLite's item overlays then leave alone (the rune pouch's runes over the bank's search)
	private static int coverX, coverY, coverW, coverH;
	/** The XP counter's height (746's, left of the orbs at the very top): overlays at the top right start under it. */
	public static final int XP_COUNTER_H = 30;

	/** Where overlays at the top left start: under the chat or a dialogue while one is shown, else the screen's top. */
	public static int overlayUnderChat() {
		return chatBottom;
	}

	/** The left edge for overlays at the top centre: past the chat or a dialogue while one is shown, else past the housing. */
	public static int overlayTopLeft() {
		return Math.max(insetLeft, chatRight);
	}

	/** The right edge for overlays at the top: left of the minimap's orbs. */
	public static int overlayTopRight(int canvasWidth) {
		return canvasWidth - ORBS_W;
	}

	/** The right edge for overlays at the bottom: left of the side tabs' grid and the panel open beside it. */
	public static int overlayBottomRight(int canvasWidth) {
		return sideLeft >= 0 ? sideLeft : canvasWidth - corner - 2 * AcademySidePanel.STONE_W;
	}

	/** Where a window [width] wide laid out at x goes: moved left until the side tabs and their open panel cover none of it, as far as the housing. */
	static int clearOfSide(int x, int width) {
		return Math.min(x, Math.max(insetLeft, overlayBottomRight(GameShell.canvasWidth) - width));
	}

	/** Whether the chat lies over this part of a window (an item's place on the canvas) this frame. */
	public static boolean chatCovers(java.awt.Rectangle r) {
		return on && coverW > 0 && r.x < coverX + coverW && r.x + r.width > coverX && r.y < coverY + coverH && r.y + r.height > coverY;
	}

	/** RuneLite's overlays (OverlayManager): whether a movable one was drawn at x, y this frame. */
	public static volatile java.util.function.BiPredicate<Integer, Integer> overlayAt = (x, y) -> false;
	/**
	 * A finger's drag that began on a movable overlay moves it, as Alt-drag does with a mouse (the
	 * party keys could not be moved): the phone's view sets it for the drag, OverlayRenderer takes it as Alt held.
	 */
	public static volatile boolean movingOverlay;

	/** The test driver's fingers: the phone's view takes "down", "move" and "up" at a game pixel as touches. */
	public interface Touch {
		void touch(String what, int x, int y);
	}

	public static volatile Touch touch;

	/**
	 * A finger's hold is opening its menu (the phone's view sets it once the hold has lasted, and opens the menu two
	 * frames on): the plugins take it for Shift, so what they add to a menu with Shift held (Mark tile, Tag, Mark object,
	 * an item's tag) is on that menu, and on no tap's (a row of theirs on top would be what a tap clicks). The game's own
	 * keys do not see it.
	 */
	public static volatile boolean holding;

	/** The phone's keyboard, up or away (the page sets it): a sheet asks for it when a line is typed. */
	public interface Keys {
		void show(boolean up);
	}

	public static volatile Keys keys;
	/** The phone's keyboard is up (the page says so): it covers the screen's lower half. */
	public static volatile boolean keyboardUp;

	public static void keyboard(boolean up) {
		Keys k = keys;
		if (k != null) {
			k.show(up);
		}
	}

	// the chat's lines (137:56) and their scroll bar (137:57); the lines' box on the canvas while the chat is plain and
	// has more lines than it shows (else empty); what a finger's drag has yet to scroll them by
	private static final int CHAT_LINES = 137, LINES = 56, LINES_BAR = 57, INPUT = 51;
	private static volatile int linesX, linesY, linesW, linesH;
	// the chat's own line ("Press Enter to Chat..." or what is being typed), while the chat is plain: a tap on it is the
	// phone's way to start typing
	private static volatile int inputX, inputY, inputW;
	private static volatile boolean inputWaits;
	private static volatile int promptY = -1; // the middle of the chat's box while it holds a prompt or a dialogue

	/** Whether a tap at x, y is on the chat's typing line: on its words. */
	public static boolean chatInputAt(int x, int y) {
		return inputW > 0 && x >= inputX && x < inputX + inputW && y >= inputY - 3 && y < inputY + 20;
	}

	/** The middle of the line being typed on in the game, on the canvas, or -1 with none: the chat's own, or a prompt's box. */
	public static int typedLine() {
		return AcademyPhoneSheet.typing() ? AcademyPhoneSheet.typedLine() : inputW > 0 ? inputY + 8 : promptY;
	}

	/** The chat's line says "Press Enter to Chat...": typing starts with Enter. */
	public static boolean chatWaitsForEnter() {
		return inputWaits;
	}
	private static final java.util.concurrent.atomic.AtomicInteger chatDrag = new java.util.concurrent.atomic.AtomicInteger();

	/** Whether a drag that starts at x, y is the chat's: on its lines, while there are more than it shows. */
	public static boolean chatAt(int x, int y) {
		return linesW > 0 && x >= linesX && x < linesX + linesW && y >= linesY && y < linesY + linesH;
	}

	/**
	 * Where a tap at x, y clicks: one just under the chat's filter buttons is on the button above it. They are 17 points
	 * tall at the glass's edge, less than a fingertip. A hold there is still the top line's own.
	 */
	public static int tapY(int x, int y) {
		return filtersW > 0 && !Cs1ScriptRunner.isMenuOpen && x >= insetLeft && x < insetLeft + filtersW && y >= FILTER_H && y < FILTER_H + FILTER_REACH ? FILTER_H / 2 : y;
	}

	/** The chat's lines move by dy pixels (a finger's drag), on the next frame. */
	public static void chatScroll(int dy) {
		chatDrag.addAndGet(dy);
	}

	private static final int ORBS_W = 224, SIDE_PANEL = 73; // the minimap with its orbs; 746's side panel layer
	private static final int RESIZABLE = 746, CHAT = 752, FILTERS = 751;
	private static final int PARCHMENT = 1, PROMPT = 3, CS_CHAT = 6, CHATBOX = 8; // 752's
	private static final int FILTER_REACH = 13; // how far under the filter buttons a tap is still theirs: half the top line
	private static volatile int filtersW; // the filter buttons' width while they show, else 0
	private static final int FILTER_H = 23, WINDOW = 6, LOG_OUT = 12; // 746:6, where windows open; its top-right X

	/** A sheet of the phone's own is up over the game (the plugin list): touches are its taps and drags, not the camera's. */
	public static boolean modal() {
		return AcademyPhoneSheet.up();
	}

	/**
	 * Whether x, y is on a window the client draws over the game (All Settings, Beta's Tests and its test box): a finger
	 * landing there is pressed at once (Hold), so a drag scrolls the window's list and no hold opens a menu over it.
	 */
	public static boolean windowAt(int x, int y) {
		return on && (AcademySettings.at(x, y) || AcademyTests.at(x, y) || AcademyWorldMap.at(x, y));
	}

	/**
	 * A finger held on such a window's list, as any phone's list takes it: dragged, the list follows it; let go without
	 * a drag, it is a click where it landed. On the phone only (a mouse's press is its click, as it always was).
	 */
	static final class Hold {
		private static final int SLOP = 10; // game pixels: about the 8 points a tap may wander on the phone's view (GameView)
		private int x = -1, y, from;
		private boolean dragged;

		/** This loop's click is a press still held (the phone's finger): kept, with the list's scroll then. */
		boolean press(int scroll) {
			if (!on || Mouse.pressedButton == 0) {
				return false;
			}
			x = Mouse.clickX;
			y = Mouse.clickY;
			from = scroll;
			dragged = false;
			return true;
		}

		boolean held() {
			return x >= 0;
		}

		/** While held: how far down the finger has moved since it landed, 0 until it has moved past the slop. */
		int dragged() {
			int dy = Mouse.lastMouseY - y;
			dragged |= Math.abs(dy) > SLOP;
			return dragged ? dy : 0;
		}

		/** The list's scroll when the finger landed. */
		int from() {
			return from;
		}

		/** The finger let go: where to click (x, y), or null after a drag. */
		int[] release() {
			int[] at = dragged ? null : new int[] {x, y};
			x = -1;
			return at;
		}
	}

	/**
	 * The screen's rounded corner in game pixels: what sits in a corner (the side tabs' grid) keeps this far from both
	 * of the corner's edges, so the glass does not cut it.
	 */
	public static int corner = Integer.getInteger("academy.phone.corner", 0);

	// what the pointer was over when the menu was last built (a frame's work): its place, and whether that was the scene
	private static long updated; // when update() last laid the game's interface out
	private static volatile long hover = -1;
	private static volatile int hoverBuilds; // frames in a row the menu was built with the pointer at that place
	/** Menus built since the client started (one a frame while none is open). */
	public static volatile int menuBuilds;

	/** A frame's menu is about to be built: the last one, still whole, says what its pointer was over. */
	static void menuBuilt() {
		if (!on || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		boolean scene = false;
		for (int i = Math.min(MiniMenu.size, MiniMenu.actions.length) - 1; i >= 0; i--) {
			scene |= MiniMenu.actions[i] == 60 || MiniMenu.actions[i] == 11; // Walk here; a spell or an item aimed at a tile
		}
		menuBuilds++;
		hoverBuilds = over(ScriptRunner.interfaceMouseX, ScriptRunner.interfaceMouseY) < 0 ? 1 : hoverBuilds + 1;
		hover = (long) ScriptRunner.interfaceMouseX << 32 | (long) (ScriptRunner.interfaceMouseY & 0x7fffffff) << 1 | (scene ? 1 : 0);
	}

	/**
	 * How many frames in a row the menu has been built for a pointer resting at x, y. The first has the place's own
	 * rows (Walk here, an interface's button); what stands in the scene there (a monster, a door) is picked while that
	 * frame is drawn and is on the menu from the second: a tap is clicked once it is (clicked sooner, a tap on a cow
	 * walked under it).
	 */
	public static int builtAt(int x, int y) {
		return over(x, y) < 0 ? 0 : hoverBuilds;
	}

	/** What a pointer resting at x, y is over: 1 the scene, 0 an interface, -1 not looked at yet (the menu is a frame's work). */
	public static int over(int x, int y) {
		long h = hover;
		return h < 0 || (int) (h >> 32) != x || (int) (h >> 1 & 0x7fffffff) != y ? -1 : (int) (h & 1);
	}

	/** Every frame, before the interfaces are drawn (with AcademySidePanel.update). */
	public static void update() {
		clearChat = false;
		chatRight = 0;
		chatBottom = 0;
		sideLeft = -1;
		coverW = 0;
		filtersW = 0;
		if (!on || InterfaceList.topLevelInterface != RESIZABLE) {
			return;
		}
		// the game has just come in (this was not called for a second: the login screen, a hop): the keyboard the
		// login was typed with goes, and with it the login's move up (logged in with Return, the game stood moved up
		// under a keyboard nobody asked for)
		long now = System.currentTimeMillis();
		if (now - updated > 1000) {
			keyboard(false);
		}
		updated = now;
		Component[] top = InterfaceList.components[RESIZABLE];
		if (top != null && top.length > SIDE_PANEL && top[SIDE_PANEL] != null) {
			sideLeft = GameShell.canvasWidth - corner - 2 * AcademySidePanel.STONE_W - (top[SIDE_PANEL].hidden ? 0 : top[SIDE_PANEL].width);
			top[LOG_OUT].hidden = true; // the corner's X: the glass cuts it, and the side tabs have the Logout door
		}
		Component[] chat = InterfaceList.components.length > CHAT ? InterfaceList.components[CHAT] : null;
		boolean plain = false;
		if (chat != null && chat.length > 12) {
			plain = !chat[CHATBOX].hidden && chat[PROMPT].hidden && chat[CS_CHAT].hidden;
			for (int i = CHATBOX + 1; i <= 12; i++) {
				plain &= chat[i].hidden;
			}
			chat[PARCHMENT].hidden = plain;
			clearChat = plain;
		}
		// the chat over the scene has no scroll bar (a parchment box on its own over the grass): a finger on the lines
		// scrolls them
		Component[] lines = InterfaceList.components.length > CHAT_LINES ? InterfaceList.components[CHAT_LINES] : null;
		int linesWide = 0, drag = chatDrag.getAndSet(0);
		if (lines != null && lines.length > LINES_BAR && lines[LINES] != null && lines[LINES_BAR] != null) {
			lines[LINES_BAR].hidden = plain;
			Component box = lines[LINES];
			int most = box.scrollMaxV - box.height;
			if (plain && chatShown && most > 0) {
				linesX = insetLeft + chat[CHATBOX].x + box.x;
				linesY = FILTER_H + chat[CHATBOX].y + box.y;
				linesH = box.height;
				linesWide = box.width;
				if (drag != 0) {
					box.scrollY = Math.max(0, Math.min(most, box.scrollY + drag));
					InterfaceList.redraw(box);
				}
			}
		}
		// a window is open (the bank, a shop: 746's main window area): the chat's lines and buttons would lie over it,
		// so they are put away until it closes, as OSRS's phone app does
		boolean window = InterfaceList.openInterfaces.get((long) (RESIZABLE << 16 | WINDOW)) != null;
		// a dialogue, a prompt or a hint (Tutorial Island's) the chat has not shown yet brings it back after the button put
		// it away; the one it was put away with stays away
		long holds = plain || chat == null ? 0 : chat[PROMPT].hidden ? 1 : 2;
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null && holds != 0; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if ((int) (p.key >>> 16) == CHAT && p.interfaceId != CHAT_LINES) {
				holds = holds * 31 + p.interfaceId;
			}
		}
		if (holds != chatHolds) {
			chatHolds = holds;
			if (holds != 0 && !chatShown) {
				chatShown = true;
				Runnable r = chatChanged;
				if (r != null) {
					r.run();
				}
			}
		}
		linesW = window ? 0 : linesWide;
		Component input = lines != null && lines.length > INPUT ? lines[INPUT] : null;
		if (plain && chatShown && !window && input != null && !input.hidden) {
			inputX = insetLeft + chat[CHATBOX].x + input.x;
			inputY = FILTER_H + chat[CHATBOX].y + input.y;
			inputWaits = input.text != null && input.text.toString().contains("Press Enter to Chat");
			// as wide as its words and no wider: the rest of the line is the scene's (a cow behind it is still tapped)
			inputW = Math.min(input.width, input.text == null ? 0 : Fonts.p12Full.getStringWidth(input.text) + 16);
		} else {
			inputW = 0;
		}
		int prompt = -1;
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId != CHAT && p.interfaceId != FILTERS) {
				continue;
			}
			Component slot = InterfaceList.getComponent((int) p.key);
			if (slot != null) { // from the window's top left corner
				// with a window open, a dialogue or a prompt goes to the bottom left, clear of the window (the character
				// designer's) and of the side panel; the filter buttons go meanwhile
				boolean below = window && !plain && p.interfaceId == CHAT;
				slot.baseX = slot.x = insetLeft;
				slot.baseY = slot.y = p.interfaceId == FILTERS ? 0 : below ? GameShell.canvasHeight - slot.height : FILTER_H;
				slot.xMode = slot.yMode = 0;
				slot.hidden = !chatShown || window && (plain || p.interfaceId == FILTERS);
				InterfaceList.update(slot);
				if (!slot.hidden && p.interfaceId == FILTERS) {
					filtersW = slot.width;
				}
				if (!slot.hidden && !below && p.interfaceId == CHAT) {
					chatRight = slot.x + slot.width;
					chatBottom = slot.y + slot.height;
				}
				if (!slot.hidden && window && p.interfaceId == CHAT) {
					coverX = slot.x;
					coverY = slot.y;
					coverW = slot.width;
					coverH = slot.height;
				}
				if (!slot.hidden && !plain && p.interfaceId == CHAT) {
					prompt = slot.y + slot.height / 2;
				}
			}
		}
		promptY = prompt;
	}

	private AcademyPhone() {
	}
}
