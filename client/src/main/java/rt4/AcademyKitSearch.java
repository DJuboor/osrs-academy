package rt4;

/**
 * academy: the rated duel's kit builder (interface 1193, the server's content.minigame.duel.RatedDuel; the cache tool's
 * DuelScreens.kt builds it). Its item search is a field in the window, as the Grand Exchange's: while the builder is
 * open the keyboard types into it (a chat-box prompt, such as Withdraw-X's amount, keeps its own), the field shows the
 * text with a blinking cursor, and each change goes to the world as a string input, which answers with the results.
 * Each result's options name its item.
 */
public final class AcademyKitSearch {
	static final int BUILDER = 1193;
	private static final int QUERY = 62, RESULT = 70, RESULTS = 24, LONGEST = 30;
	private static final StringBuilder query = new StringBuilder();
	private static boolean wasOpen;

	/** The builder has the keyboard (AcademyChat.filterKeys); a new builder starts with an empty search. */
	public static boolean searching() {
		boolean open = open();
		if (open != wasOpen) {
			wasOpen = open;
			query.setLength(0);
		}
		return open && !AcademyChat.promptOpen();
	}

	private static boolean open() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == BUILDER) {
				return true;
			}
		}
		return false;
	}

	/** The frame's key queue: typing goes to the search, sent on when it changed. Empties the queue. */
	public static void keys() {
		String before = query.toString();
		for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (code == Keyboard.KEY_BACK_SPACE) {
				if (query.length() > 0) {
					query.setLength(query.length() - 1);
				}
			} else if (c >= 32 && c < 127 && query.length() < LONGEST) {
				query.append((char) c);
			}
		}
		InterfaceList.keyQueueSize = 0;
		if (!before.equals(query.toString())) {
			JagString s = JagString.of(query.toString());
			Protocol.outboundBuffer.p1isaac(ClientProt.RESUME_P_STRINGDIALOG);
			Protocol.outboundBuffer.p1(s.length() + 1);
			Protocol.outboundBuffer.pjstr(s);
		}
	}

	/** Every frame while it is open: the field's text and cursor, and the results' options' item names. */
	public static void update() {
		Component[] all = InterfaceList.components == null || InterfaceList.components.length <= BUILDER ? null : InterfaceList.components[BUILDER];
		if (!wasOpen || all == null || all.length <= RESULT + 2 * RESULTS) {
			return;
		}
		boolean blink = client.loop / 20 % 2 == 0;
		JagString text = JagString.of(query + (blink ? "*" : ""));
		if (all[QUERY].text == null || !all[QUERY].text.strEquals(text)) {
			all[QUERY].text = text;
			InterfaceList.redraw(all[QUERY]);
		}
		for (int i = 0; i < RESULTS; i++) {
			Component c = all[RESULT + 2 * i];
			if (c.objId >= 0) {
				c.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(c.objId));
			}
		}
	}

	private AcademyKitSearch() {
	}
}
