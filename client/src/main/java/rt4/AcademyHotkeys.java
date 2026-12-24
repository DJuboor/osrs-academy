package rt4;

/**
 * academy: OSRS's keys for the side tabs. Each tab has a key, set in All Settings by clicking its row and pressing any key
 * (kept in academy-settings.json as the client's own key code); a key fires the tab button's own first op, as a click does.
 * Function keys work at any time; any other key only while you are not typing (Press Enter to Chat on, the chat line
 * closed), so letters still type. F12 is Report a bug by default.
 */
public final class AcademyHotkeys {
	/** The tabs, as their buttons' first op reads. "Co-pilot" is the client's own tab; "Report a bug" opens its box (AcademyBugReport). */
	public static final String[] TABS = {"Combat Styles", "Stats", "Quest List", "Inventory", "Worn Equipment", "Prayer List", "Magic Spellbook", "Friends List", AcademyCopilot.TAB_NAME, "Clan Chat", "Options", "Follower Details", "Emotes", "Music Player", AcademyBugReport.KEY_NAME};
	private static final int TAB_SELECTED = 1030; // a tab button's sprite while its panel is open
	/** Each tab's key: 0 none, else the client's own key code (1-12 are F1-F12). */
	public static final int[] keys = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 0, 0, 0, 12};

	/** A tab takes a key; a tab that had it gives it up. */
	public static void set(int tab, int key) {
		if (key != 0) {
			for (int i = 0; i < keys.length; i++) {
				if (keys[i] == key) {
					keys[i] = 0;
				}
			}
		}
		keys[tab] = key;
	}

	/** The frame's keys: function keys bound to a tab fire it and leave the queue. */
	public static void filterKeys() {
		int kept = 0;
		for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (code == 13 && AcademyFleet.back()) {
				continue; // Esc in a watch begun at a Fleet view tile: the tiles again
			}
			if (!fire(code, c)) {
				InterfaceList.keyCodes[kept] = code;
				InterfaceList.keyChars[kept] = c;
				kept++;
			}
		}
		InterfaceList.keyQueueSize = kept;
	}

	/** Keys a tab can't take: Esc (it cancels the setting), Enter (it opens the chat line), Backspace (it clears), the modifiers. */
	public static boolean bindable(int code) {
		return code > 0 && code != 13 && code != Keyboard.KEY_ENTER && code != Keyboard.KEY_BACK_SPACE && code != Keyboard.KEY_SHIFT && code != Keyboard.KEY_CTRL && code != Keyboard.KEY_ALT;
	}

	private static String[] names;

	/** A key code's name, as the keyboard labels it: "F5", "Q", "Tab". */
	public static String name(int code) {
		if (code <= 0) {
			return "None";
		}
		if (names == null) {
			String[] n = new String[256];
			for (int awt = 0; awt < Keyboard.CODE_MAP.length; awt++) {
				int c = Keyboard.CODE_MAP[awt];
				if (c > 0 && c < n.length && n[c] == null) {
					n[c] = java.awt.event.KeyEvent.getKeyText(awt);
				}
			}
			names = n;
		}
		return code < names.length && names[code] != null ? names[code] : "Key " + code;
	}

	private static boolean fire(int code, int c) {
		if (code < 1 || client.gameState != 30) {
			return false;
		}
		boolean function = code <= 12;
		if (!function && (!AcademyChat.enterChat || AcademyChat.typing || AcademyPrompt.isOpen() || AcademyCopilot.typing || AcademyChat.promptOpen())) {
			return false; // the key is someone's typing
		}
		// a number answers an open menu that takes numbers only (AcademyChat): a dialogue's options, Make-X, the build menu;
		// its press comes as the key (16-24) with no character, then its character with no key (Keyboard), so either one is
		// the number
		if ((c >= '1' && c <= '9' || code >= 16 && code <= 24) && (AcademyChat.dialogueButtonCount() > 0 || AcademyMakeX.isOpen() || AcademyBuildMenu.isOpen())) {
			return false;
		}
		if (!function && (AcademyPortalNexus.isOpen() || AcademyJewelleryBox.isOpen())) {
			return false; // their places are 1-9, then letters: every key but a function key is theirs
		}
		for (int i = 0; i < keys.length; i++) {
			if (keys[i] == code) {
				open(AcademyAiPlay.tabKey(TABS[i]));
				return true;
			}
		}
		return false;
	}

	/** The side tab whose panel is open, or null. */
	static String shown() {
		int top = InterfaceList.topLevelInterface;
		Component[] all = top >= 0 && top < InterfaceList.components.length ? InterfaceList.components[top] : null;
		if (all != null) {
			for (Component c : all) {
				if (c != null && c.spriteId == TAB_SELECTED && c.ops != null && c.ops.length > 0 && c.ops[0] != null && java.util.Arrays.asList(TABS).contains(c.ops[0].toString())) {
					return c.ops[0].toString();
				}
			}
		}
		return null;
	}

	static void open(String tab) {
		if (tab.equals(AcademyBugReport.KEY_NAME)) {
			AcademyBugReport.key();
			return;
		}
		if (tab.equals(AcademyCopilot.TAB_NAME)) {
			AcademyCopilot.openTab();
			return;
		}
		Component button = tabButton(tab);
		if (button != null) {
			AcademyCopilot.closeTab();
			AcademyToolbelt.tabChosen();
			ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, AcademyFriends.tabButton(button.id)); // the Friends key opens the list viewed last
		}
	}

	/** The top-level interface's visible button with this first op. */
	private static Component tabButton(String tab) {
		int top = InterfaceList.topLevelInterface;
		Component[] all = top >= 0 && top < InterfaceList.components.length ? InterfaceList.components[top] : null;
		if (all == null) {
			return null;
		}
		for (Component c : all) {
			if (c != null && !c.hidden && c.ops != null && c.ops.length > 0 && c.ops[0] != null && tab.equals(c.ops[0].toString())) {
				return c;
			}
		}
		return null;
	}

	private AcademyHotkeys() {
	}
}
