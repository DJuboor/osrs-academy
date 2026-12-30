package rt4;

/**
 * academy: OSRS-style chat input in place of the 2009 always-typing chat box.
 *
 * Enter starts a chat line and Enter sends it; until then, keys are hotkeys instead of chat: 1-9 pick the dialogue
 * option with that number, space continues a dialogue, and plain letters go nowhere. Input prompts the server opens
 * in the chat box ("Enter amount:" and friends) take typing as before. The quick chat button and its menu are gone.
 *
 * Keys are filtered in InterfaceList's per-loop key queue right after the client fills it, so the chat box scripts
 * only ever see what a focused chat line should.
 */
public final class AcademyChat {
	private static final int CHATTOP = 752;
	private static final int PROMPT_LAYER = 3; // 752:3, the layer of a server input prompt's title and typed text
	private static final int[] CHAT_SLOTS = {6, 8, 12}; // cs chatbox, chatbox and dialogue slots under 752
	private static final int KEY_ESCAPE = 13, KEY_SPACE = 83, KEY_TAB = 80;
	private static final int INPUT_VARCSTR = 1; // the chat line's text, as the chat script keeps it

	/**
	 * The "/" commands, the players' one set (staff keep "::"): typing "/" lists the commands matching
	 * what is typed above the input line; Tab completes the highlighted one (again: the next), Up and Down move the
	 * highlight, Enter or a click takes it, Esc closes the list. /help lists them all. The client's own run here, the
	 * world's go to it as a "/name args" command line (the server's PlayerCommands), the co-pilot's as "::copilot ...". The Chat
	 * group names a channel outright: /all (public), /clan, /private, /reply. A line whose first word is a command (or a
	 * familiar alias of one: /c, /p, /r) runs it; any other "/" line is clan chat in a channel, as 530 had it, and
	 * "Unknown command" outside one: never public chat. 530 has no friends or trade channel (its clan chat is OSRS's
	 * friends chat, Trade and Assist are filters), so there is no /friends or /trade.
	 */
	private static final String[][] ALL = { // name, args, description, who runs it (c the client, s the world, a the co-pilot), group
		{"help", "", "list every command", "c", "Game"},
		{"all", "<message>", "say it in public chat", "s", "Chat"},
		{"clan", "<message>", "say it in your clan chat channel", "s", "Chat"},
		{"private", "<name> <message>", "send a private message (Tab completes a friend's name)", "s", "Chat"},
		{"reply", "<message>", "reply to the last private message you were sent", "s", "Chat"},
		{"route", "[clue | x y plane | off] [wild]", "draw the way there, or Shift-click the world map", "s", "Game"},
		{"bankprivacy", "", "hide your bank from the hiscores, or show it again", "s", "Game"},
		{"bug", "<what went wrong>", "report a bug, with your screen and game state", "c", "Game"},
		{"groupfinder", "", "open the Group Finder", "s", "Game"},
		{"settings", "", "open All Settings", "c", "Game"},
		{"swap", "<target>=<option>", "left-click swap (no option removes it)", "c", "Game"},
		{"swaps", "", "list the left-click swaps", "c", "Game"},
		{"wiki", "<page>", "open a page of the wiki", "c", "Game"},
		{"zoom", "<250-1200>", "camera zoom (600 is the original)", "c", "Game"},
		{"copilot", "<goal or message>", "hand the controls to your co-pilot, or tell it something", "a", "Co-pilot"},
		{"copilot status", "", "the co-pilot's state", "a", "Co-pilot"},
		{"copilot pause", "", "pause the co-pilot", "a", "Co-pilot"},
		{"copilot resume", "", "give the controls back to the co-pilot", "a", "Co-pilot"},
		{"copilot stop", "", "stop the co-pilot; you have the controls", "a", "Co-pilot"},
	};
	/** The commands this world has: ALL, without the co-pilot's while AI play is off (AcademyAiPlay). */
	static String[][] commands() {
		return AcademyAiPlay.commands(ALL);
	}
	/** The OSRS habits, and /mcp (the co-pilot's old name), run as the command they stand for; not in the list. */
	private static final java.util.Map<String, String> ALIASES = java.util.Map.of("c", "clan", "p", "all", "r", "reply", "mcp", "copilot"),
		ALIASES_NO_AI = java.util.Map.of("c", "clan", "p", "all", "r", "reply"); // no co-pilot, so no /mcp
	/** A command line to the world (Cheat's "::" form) and a line in the chat; tests catch them. */
	static java.util.function.Consumer<String> send = line -> Cheat.sendCheatPacket(JagString.of(line));
	static java.util.function.Consumer<String> say = text -> Chat.add(JagString.EMPTY, 0, JagString.of(text));
	/** A dialogue button's click to the world; tests catch it. */
	static java.util.function.Consumer<Component> press = c -> MiniMenu.sendComponentClickPacket(c.createdComponentId, c.id);
	/** In a clan channel: there a "/" line that is no command is the channel's chat. */
	static java.util.function.BooleanSupplier inClan = () -> ClanChat.name != null;
	/** The line Esc closed the list on: it stays closed until the line changes. */
	private static String dismissed;
	private static final int ROWS = 6;
	private static int selected;
	public static boolean typing;
	private static int typed; // printable characters on the current chat line, so Enter on an empty line just unfocuses

	/** Back at the title screen (client.setGameState): the chat line is closed and empty, as a new login finds it. */
	public static net.runelite.api.coords.WorldPoint clueDestination;

	static void loggedOut() {
		clueDestination = null;
		typing = false;
		setInput("");
		dismissed = null;
		selected = 0;
	}

	/** Called right after the client drains the keyboard into InterfaceList's key queue, in the game state. */
	/** All Settings: Enter opens the chat line (off: typing always chats, as 530 did). */
	public static boolean enterChat = true;

	public static void filterKeys() {
		if (AcademySettings.open) { // the settings' search has the keyboard
			AcademySettings.keys();
			return;
		}
		if (AcademyWorldMap.keys()) { // Ctrl+M, and the floating world map's search has the keyboard
			return;
		}
		if (AcademyBankPresets.searching()) { // the bank presets' icon search has the keyboard
			AcademyBankPresets.keys();
			return;
		}
		AcademyHotkeys.filterKeys(); // OSRS's function keys for the tabs
		if (!enterChat) {
			typing = true;
		}
		if (AcademyPrompt.isOpen()) { // a RuneLite plugin's text prompt has the keyboard
			AcademyPrompt.keys();
			return;
		}
		if (AcademyKitSearch.searching()) { // the rated duel's kit builder's item search has the keyboard
			AcademyKitSearch.keys();
			return;
		}
		if (AcademyFleetBank.typing()) { // the Fleet view's Bank search has the keyboard
			AcademyFleetBank.keys();
			return;
		}
		if (AcademyFleetCommand.keys()) { // the Fleet view's Command: its text box, its groups' numbers
			return;
		}
		if (AcademyCopilot.typing) { // the co-pilot's goal box has the keyboard
			AcademyCopilot.keys();
			return;
		}
		if (deferredSize > 0) { // last frame's keys from an Enter or Tab on, ahead of this frame's
			int now = InterfaceList.keyQueueSize, room = Math.min(now, InterfaceList.keyCodes.length - deferredSize);
			System.arraycopy(InterfaceList.keyCodes, 0, InterfaceList.keyCodes, deferredSize, room);
			System.arraycopy(InterfaceList.keyChars, 0, InterfaceList.keyChars, deferredSize, room);
			System.arraycopy(deferredCodes, 0, InterfaceList.keyCodes, 0, deferredSize);
			System.arraycopy(deferredChars, 0, InterfaceList.keyChars, 0, deferredSize);
			InterfaceList.keyQueueSize = deferredSize + room;
			deferredSize = 0;
		}
		searchNow();
		int n = InterfaceList.keyQueueSize;
		if (n == 0) {
			return;
		}
		boolean prompt = inputPromptOpen();
		// a dialogue's continue or options cover the chat line: space and the digits are the dialogue's even when the line
		// behind it was left open (after an Enter nobody saw take, space typed into the hidden line)
		boolean dialogue = !prompt && dialogueButtons() != null;
		int kept = 0;
		String pasted = "";
		for (int i = 0; i < n; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			boolean line = typing && !dialogue; // the chat line has the keys
			if (line && !prompt && kept > 0 && (code == Keyboard.KEY_ENTER || code == KEY_TAB)) {
				// the keys kept so far reach the chat line only after this frame: Enter or Tab read it next frame
				deferredSize = Math.min(n - i, deferredCodes.length);
				System.arraycopy(InterfaceList.keyCodes, i, deferredCodes, 0, deferredSize);
				System.arraycopy(InterfaceList.keyChars, i, deferredChars, 0, deferredSize);
				break;
			}
			boolean keep;
			if (prompt && pasteKey(code, c)) {
				if (code == KEY_V) {
					pasted += clipboardLine().trim(); // into a prompt (a setup code, a friend's name) as if typed, after this frame's keys
				}
				keep = false;
			} else if (prompt) {
				keep = true;
			} else if (line && code == KEY_ESCAPE && listShown()) { // Esc closes the command list first
				dismissed = input();
				keep = false;
			} else if (line && code == KEY_ESCAPE) { // then cancels the line, as OSRS's does
				typing = false;
				setInput("");
				keep = false;
			} else if (line && code == KEY_TAB) {
				complete();
				keep = false;
			} else if (line && (code == Keyboard.KEY_UP || code == Keyboard.KEY_DOWN) && listShown()) {
				// the list stands on the line, its first command lowest: Up climbs it
				int size = matches(input()).size(), sel = selected % size;
				selected = (sel + (code == Keyboard.KEY_UP ? 1 : size - 1)) % size;
				keep = false;
			} else if (line && (code == Keyboard.KEY_UP || code == Keyboard.KEY_DOWN)) {
				recall(code == Keyboard.KEY_UP ? -1 : 1);
				keep = false;
			} else if (line && (pasteKey(code, c) || shortcut() && (code == KEY_C || c == 'c' || c == 'C' || c == 3))) {
				if (code == KEY_V) { // the key's press pastes; its typed character (or Ctrl+V's 22) goes nowhere
					paste();
				} else if (code == KEY_C) {
					copy.accept(input());
				}
				keep = false;
			} else if (line && code == Keyboard.KEY_ENTER && remember(input()) && enter()) { // a command: taken or run
				keep = false;
			} else if (line) {
				if (code == Keyboard.KEY_ENTER) {
					remember(input());
					typing = false;
					keep = typed > 0 || !input().isEmpty(); // Enter on an empty line opened quick chat in 2009; here it just leaves the chat line (a staff Page Up recall fills the line without typing)
					typed = 0;
				} else {
					keep = true;
					if (c >= 32 && c < 127) {
						typed++;
					} else if (code == Keyboard.KEY_BACK_SPACE && typed > 0) {
						typed--;
					}
				}
			} else if (code == Keyboard.KEY_ENTER) {
				typing = true;
				typed = 0;
				keep = false;
			} else if (c == '/') { // "/" opens the line with the command's slash in it
				typing = true;
				typed = 1;
				dismissed = null;
				selected = 0;
				keep = true;
			} else if (AcademyPortalNexus.key(c)) { // academy: the Portal Nexus's teleports, 1-9 then A-Z
				keep = false;
			} else if (AcademyJewelleryBox.key(c)) { // academy: the jewellery box's places, 1-9 then A-O
				keep = false;
			} else if (c >= '1' && c <= '9') {
				if (!AcademyMakeX.key(c - '1') && !AcademyBuildMenu.key(c - '1')) { // academy: OSRS's Make-X menu and the build menu take the item's number
					clickDialogue(c - '1', false);
				}
				keep = false; // with no dialogue the digit went into the hidden chat line, sent by nothing
			} else if (code == KEY_SPACE) {
				if (!AcademyMakeX.key(0)) { // academy: and space for its first item
					clickDialogue(0, true);
				}
				keep = false;
			} else if (code == KEY_ESCAPE && AcademySubmenu.escape()) { // an open menu first, as OSRS's Esc
				keep = false;
			} else if (code == KEY_ESCAPE && AcademyToolbelt.open()) { // and the toolbelt's panel, through its own Close
				AcademyToolbelt.close();
				keep = false;
			} else if (code == KEY_ESCAPE && InterfaceList.topLevelInterface == WORLD_MAP) { // the world map: its Close button
				ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, WORLD_MAP << 16 | WORLD_MAP_CLOSE);
				keep = false;
			} else if (code == KEY_ESCAPE && mainInterfaceOpen()) { // Esc closes the open window, as OSRS's does
				ClientProt.closeWidget(); // what its close button sends
				keep = false;
			} else {
				keep = c < 32 || c >= 127 || code == KEY_ESCAPE; // function keys, arrows and the like still reach the client
			}
			if (keep) {
				InterfaceList.keyCodes[kept] = code;
				InterfaceList.keyChars[kept] = c;
				kept++;
			}
		}
		for (int i = 0; i < pasted.length() && kept < InterfaceList.keyCodes.length; i++) {
			InterfaceList.keyCodes[kept] = -1;
			InterfaceList.keyChars[kept++] = pasted.charAt(i);
		}
		InterfaceList.keyQueueSize = kept;
	}

	private static final int WORLD_MAP = 755, WORLD_MAP_CLOSE = 3; // the world map's own top level and its Close (WorldMapInterface)
	static final int KEY_C = 66, KEY_V = 67; // Keyboard's codes for the C and V keys
	private static final int MAX_LINE = 80; // the longest line the server takes
	/** The lines sent, oldest first, for Up and Down; [recalled] is history.size() on a fresh line. */
	static final java.util.List<String> history = new java.util.ArrayList<>();
	private static int recalled;
	static java.util.function.Supplier<String> clipboard = () -> {
		try {
			return String.valueOf(java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().getData(java.awt.datatransfer.DataFlavor.stringFlavor));
		} catch (Exception e) {
			return "";
		}
	};
	static java.util.function.Consumer<String> copy = text -> {
		java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(text);
		java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
	};

	/** Ctrl, or Cmd on a Mac, is held. */
	static boolean shortcut() {
		return Keyboard.pressedKeys[Keyboard.KEY_CTRL] || Keyboard.meta;
	}

	/** A line sent: kept for Up (the last 50, no repeat of the one before), and Up starts again from the newest. Always true. */
	private static boolean remember(String line) {
		if (!line.isEmpty() && (history.isEmpty() || !history.get(history.size() - 1).equals(line))) {
			history.add(line);
			if (history.size() > 50) {
				history.remove(0);
			}
		}
		recalled = history.size();
		return true;
	}

	/** Up (-1) to older lines sent, Down (+1) to newer; past the newest, an empty line. */
	private static void recall(int step) {
		recalled = Math.max(0, Math.min(history.size(), recalled + step));
		setInput(recalled < history.size() ? history.get(recalled) : "");
	}

	/** Ctrl+V: the key's press, or the character it types (a v, or 22). */
	private static boolean pasteKey(int code, int c) {
		return shortcut() && (code == KEY_V || c == 'v' || c == 'V' || c == 22);
	}

	private static String clipboardLine() {
		return clipboard.get().replaceAll("[\\r\\n\\t]+", " ").replaceAll("[^\\x20-\\x7e]", "");
	}

	private static final java.util.regex.Pattern SETUP_CODE = java.util.regex.Pattern.compile("^Setup code ([A-Z0-9]{10}) ");

	/** The world's line for a shared setup (BankPresets) puts its code on the clipboard; the line, saying so once it has. */
	static JagString setupCode(int type, JagString message) {
		java.util.regex.Matcher m = type != 0 || message == null ? null : SETUP_CODE.matcher(message.toString());
		if (m == null || !m.find()) {
			return message;
		}
		try {
			copy.accept(m.group(1));
		} catch (Exception | LinkageError e) {
			return message; // no clipboard here: the line still has the code
		}
		return JagString.of("Setup code " + m.group(1) + " copied: " + message.toString().substring(m.end()));
	}

	/** The clipboard's text at the end of the line, on one line and as long as the server takes. */
	private static void paste() {
		String line = input() + clipboardLine();
		setInput(line.length() > MAX_LINE ? line.substring(0, MAX_LINE) : line);
	}

	private static int lineX = -1, lineY = -1;
	private static final int[] deferredCodes = new int[128], deferredChars = new int[128];
	private static int deferredSize;
	/** The co-pilot's lines in chat: "Co-pilot:" in black and what it says in this colour (Settings > Chat). */
	public static int copilotColour = 0x00606a;
	private static final String COPILOT = "Co-pilot: ";

	/** A chat line as drawn: the co-pilot's own ("Co-pilot: ...") in its colours. */
	public static JagString styleLine(Component component, JagString text) {
		if ((component.id >>> 16) != 137 || text == null || text.length() < COPILOT.length()) {
			return text;
		}
		String s = text.toString();
		if (s.startsWith(COPILOT_MORE)) {
			return JagString.of("<col=" + String.format("%06x", copilotColour) + ">" + s.substring(COPILOT_MORE.length()));
		}
		int at = s.indexOf(COPILOT);
		if (at < 0 || s.indexOf('>', 0) >= 0 && at > s.lastIndexOf('>') + 1) {
			return text;
		}
		String body = s.substring(at + COPILOT.length()).replace('\u2019', '\'').replace("\u00e2\u20ac\u2122", "'");
		return JagString.of(s.substring(0, at) + "<col=000000>Co-pilot:</col> <col=" + String.format("%06x", copilotColour) + ">" + body);
	}

	/** A component was drawn at x, y: the chat line's place, for the command list above it. */
	public static void drawn(Component c, int x, int y) {
		Component line = inputLine();
		if (c == line) {
			lineX = x;
			lineY = y;
		}
	}

	/** Where the chat line was drawn (-1 before it was), for prompts standing on it. */
	static int lineX() {
		return lineX;
	}

	static int lineY() {
		return lineY;
	}

	private static String input() {
		JagString v = VarcDomain.varcstrs[INPUT_VARCSTR];
		return v == null ? "" : v.toString();
	}

	/** The chat line as it is being typed, after a "*"; "" when nothing is (AcademyHandover). */
	static String line() {
		return typing ? "*" + input() : "";
	}

	/** Goes on with what [line] said in another client. */
	static void line(String was) {
		if (!was.isEmpty()) {
			typing = true;
			setInput(was.substring(1));
		}
	}

	private static void setInput(String text) {
		VarcDomain.varcstrs[INPUT_VARCSTR] = JagString.of(text);
		VarcDomain.updatedVarcstrs[VarcDomain.updatedVarcstrsWriterIndex++ & 0x1F] = INPUT_VARCSTR;
		typed = text.length();
		// the line shows what the script set last; set it again as the script would ("name: text*")
		Component line = inputLine();
		if (line != null) {
			String s = line.text == null ? "" : line.text.toString();
			int colon = s.indexOf(": ");
			if (colon > 0) {
				line.text = JagString.of(s.substring(0, colon + 2) + "<col=0000ff>" + (typing ? text + "*" : "Press Enter to Chat..."));
			}
		}
	}

	/** The chat line component, 137:51 (the one the script writes "name<img=3>: text" into). */
	private static Component inputLine() {
		Component[] all = InterfaceList.components.length > 137 ? InterfaceList.components[137] : null;
		return all != null && all.length > 51 ? all[51] : null;
	}

	/** The commands matching a "/" input: the name being typed, or the command whose arguments are being typed. */
	static java.util.List<String[]> matches(String input) {
		java.util.List<String[]> out = new java.util.ArrayList<>();
		if (!input.startsWith("/") || AcademyStaff.hidden()) { // no list for a player where the commands are not shown
			return out;
		}
		String typedText = input.substring(1).toLowerCase();
		for (String[] cmd : commands()) {
			if (cmd[0].startsWith(typedText) || !cmd[1].isEmpty() && typedText.startsWith(cmd[0] + " ")) {
				out.add(cmd);
			}
		}
		return out;
	}

	private static void complete() {
		String in = input();
		if (in.toLowerCase().startsWith("/private ")) { // the name: the first friend whose name starts so
			String part = in.substring(9);
			for (int i = 0; i < FriendsList.size && part.indexOf(' ') < 0; i++) {
				String name = FriendsList.usernames[i] == null ? "" : FriendsList.usernames[i].toString();
				if (!name.isEmpty() && name.toLowerCase().startsWith(part.toLowerCase())) {
					setInput("/private " + name.replace(' ', '_') + " ");
					return;
				}
			}
			return;
		}
		java.util.List<String[]> found = matches(in);
		if (found.isEmpty()) {
			return;
		}
		String form = form(found.get(selected % found.size()));
		if (in.length() > form.length() && in.toLowerCase().startsWith(form)) {
			return; // its arguments are being typed: Tab leaves them be
		}
		if (input().equals(form)) {
			selected = (selected + 1) % found.size();
			form = form(found.get(selected));
		}
		setInput(form);
	}

	private static String form(String[] cmd) {
		return "/" + cmd[0] + (cmd[1].isEmpty() ? "" : " ");
	}

	/** The command list is showing: a "/" line with commands to match, and Esc has not closed it on this line. */
	static boolean listShown() {
		return typing && !input().equals(dismissed) && !matches(input()).isEmpty();
	}

	/**
	 * Enter on the line: true when it was a command's. With the list showing, a highlighted command whose name is still
	 * being typed is taken (as a click on it); otherwise the line runs as typed.
	 */
	static boolean enter() {
		String in = input();
		if (listShown()) {
			java.util.List<String[]> found = matches(in);
			String[] cmd = found.get(selected % found.size());
			String name = in.substring(1).toLowerCase();
			// a name still being typed, or one typed whole whose arguments are still to come ("/c" fills "/c ")
			if (cmd[0].startsWith(name) && (!cmd[0].equals(name) || !cmd[1].isEmpty())) {
				take(cmd);
				return true;
			}
		}
		return runCommand(in);
	}

	/** A command picked from the list: one without arguments runs, one with them waits on the line for them. */
	static void take(String[] cmd) {
		if (cmd[1].isEmpty()) {
			runCommand("/" + cmd[0]);
		} else {
			selected = 0;
			setInput(form(cmd));
		}
	}

	/**
	 * A "/" line: a known command runs (true). An unknown one is a clan channel's chat, as 530 had it (false: the chat
	 * script sends it), and outside a channel "Unknown command" (true: it goes nowhere). "//" is the world's global chat.
	 */
	static boolean runCommand(String input) {
		if (!input.startsWith("/") || input.length() < 2 || input.startsWith("//")) {
			return false;
		}
		String body = input.substring(1).trim();
		String typedWord = body.split(" ")[0].toLowerCase();
		String args = body.length() > typedWord.length() ? body.substring(typedWord.length()).trim() : "";
		String word = AcademyAiPlay.says(ALIASES, ALIASES_NO_AI).getOrDefault(typedWord, typedWord);
		String[] known = null;
		for (String[] cmd : commands()) {
			if (cmd[0].split(" ")[0].equals(word)) {
				known = cmd;
				break;
			}
		}
		if (word.equals("help") && AcademyStaff.hidden()) {
			known = null;
		}
		if (known == null && inClan.getAsBoolean()) {
			return false;
		}
		if (known == null) {
			say.accept("Unknown command: /" + word.replace('<', '(').replace('>', ')') + (AcademyStaff.hidden() ? "" : " (try /help)"));
		} else if (known[3].equals("c")) {
			runClient(word, args);
		} else if (word.equals("route") && (args.equalsIgnoreCase("clue") || args.equalsIgnoreCase("clue wild"))) {
			var c = clueDestination;
			if (c == null) {
				say.accept("Enable Clue Scrolls and open a clue with a known location.");
			} else {
				send.accept("::/route " + c.getX() + " " + c.getY() + " " + c.getPlane() + (args.contains(" ") ? " wild" : ""));
			}
		} else if (known[3].equals("s")) {
			send.accept("::/" + word + (args.isEmpty() ? "" : " " + args)); // Cheat sends what follows "::"
		} else {
			send.accept("::" + word + (args.isEmpty() ? "" : " " + args));
		}
		selected = 0;
		dismissed = null;
		typing = false;
		typed = 0;
		setInput("");
		return true;
	}

	/** /help: every command with what it does, the game's and the co-pilot's apart. */
	private static void help() {
		for (String group : AcademyAiPlay.says(new String[] {"Chat", "Game", "Co-pilot"}, new String[] {"Chat", "Game"})) {
			say.accept("<col=7f0000>" + group + " commands:");
			for (String[] cmd : commands()) {
				if (cmd[4].equals(group)) {
					say.accept("<col=0000ff>" + usage(cmd) + "</col> - " + cmd[2]);
				}
			}
		}
	}

	/** "/name args", the arguments' angle brackets as round ones (<...> would be a tag). */
	private static String usage(String[] cmd) {
		return "/" + cmd[0] + (cmd[1].isEmpty() ? "" : " " + cmd[1].replace('<', '(').replace('>', ')'));
	}

	private static void runClient(String word, String args) {
		switch (word) {
			case "help":
				help();
				break;
			case "wiki":
				AcademyWiki.openPage(args);
				break;
			case "swap":
				message(AcademyMenu.command(args));
				break;
			case "swaps":
				message(AcademyMenu.command(null));
				break;
			case "settings":
				AcademySettings.show();
				break;
			case "bug":
				AcademyBugReport.report(args);
				break;
			case "zoom":
				try {
					Camera.ZOOM = AcademyCamera.clampZoom(Integer.parseInt(args)); // academy: the Camera plugin's limits when it is on
					AcademySettings.save(); // kept for the next start, as the wheel's zoom is
				} catch (NumberFormatException e) {
					message("Zoom takes a number from " + AcademyCamera.minZoom() + " to " + AcademyCamera.maxZoom() + ".");
				}
				break;
		}
	}

	private static void message(String text) {
		say.accept(text);
	}

	// the command list in the chat box's own look: its parchment, a dark wood edge with a lighter inner line, black text
	// as the chat's lines are and the line's typing blue on the highlighted row
	private static final int PARCHMENT = 0xdccba5, EDGE = 0x463c2f, INNER = 0xb3a383, BAND = 0xc2ad83;
	private static final int NAME = 0x000000, ARGS = 0x6e5d40, TEXT = 0x4f4330, PICKED = 0x0000ff;
	// where the list was drawn, for the mouse (a tap on the phone): its left, width, bottom, row height, first row shown
	// and rows shown; listW 0 while it is not showing
	private static int listX, listW, listBottom, listRow, listFirst, listRows;
	private static int hoverX = -1, hoverY = -1;
	private static long handledClick = -1;

	private static void fill(int x, int y, int w, int h, int color) {
		if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y, w, h, color);
		} else {
			SoftwareRaster.fillRect(x, y, w, h, color);
		}
	}

	private static int width(Font font, String s) {
		return font.getStringWidth(JagString.of(s));
	}

	/** The row of the list under x, y (an index into the matches), or -1. */
	private static int rowAt(int x, int y) {
		if (listW == 0 || x < listX || x >= listX + listW || y >= listBottom - 3 || y < listBottom - 3 - listRows * listRow) {
			return -1;
		}
		return listFirst + (listBottom - 3 - 1 - y) / listRow;
	}

	/** After the interfaces: the matching commands above the chat line, the first nearest it, at most ROWS at once. */
	public static void drawCommands() {
		boolean moved = Mouse.lastMouseX != hoverX || Mouse.lastMouseY != hoverY;
		int over = rowAt(Mouse.lastMouseX, Mouse.lastMouseY); // on the list as the last frame drew it
		hoverX = Mouse.lastMouseX;
		hoverY = Mouse.lastMouseY;
		listW = 0;
		if (!listShown() || Fonts.p12Full == null || inputLine() == null || lineX < 0) {
			return;
		}
		java.util.List<String[]> found = matches(input());
		if (moved && over >= 0 && over < found.size()) { // the mouse over a row highlights it, as a menu's does; the keys move it from there
			selected = over;
		}
		int sel = selected % found.size();
		int first = Math.max(0, Math.min(sel - ROWS + 1, found.size() - ROWS));
		int shown = Math.min(ROWS, found.size() - first);
		int row = AcademyPhone.on ? 22 : 15; // a finger's row on the phone
		int nameW = 0, textW = 0;
		for (String[] cmd : found) { // the widest of all, so the list keeps its width as it scrolls
			nameW = Math.max(nameW, width(Fonts.p12Full, usage(cmd)));
			textW = Math.max(textW, width(Fonts.p12Full, cmd[2]));
		}
		boolean scrolls = found.size() > ROWS;
		int x = lineX - 3, bottom = lineY - 1; // the list stands on the line, as the chat's own lines do
		int w = Math.min(486, 8 + nameW + 14 + textW + 10 + (scrolls ? 8 : 0)), h = shown * row + 6, top = bottom - h;
		fill(x, top, w, h, EDGE);
		fill(x + 1, top + 1, w - 2, h - 2, INNER);
		fill(x + 2, top + 2, w - 4, h - 4, PARCHMENT);
		for (int i = 0; i < shown; i++) {
			String[] cmd = found.get(first + i);
			boolean on = first + i == sel;
			int rowTop = bottom - 3 - (i + 1) * row, base = rowTop + row / 2 + 5;
			if (on) {
				fill(x + 2, rowTop, w - 4 - (scrolls ? 8 : 0), row, BAND);
			}
			String name = "/" + cmd[0];
			Fonts.p12Full.renderLeft(JagString.of(name), x + 6, base, on ? PICKED : NAME, -1);
			if (!cmd[1].isEmpty()) {
				Fonts.p12Full.renderLeft(JagString.of(usage(cmd).substring(name.length())), x + 6 + width(Fonts.p12Full, name), base, ARGS, -1);
			}
			Fonts.p12Full.renderLeft(JagString.of(cmd[2]), x + 6 + nameW + 14, base, on ? NAME : TEXT, -1);
		}
		if (scrolls) { // a thin bar on the right: where the rows shown are among them all, the first at the bottom
			int trackTop = top + 3, trackH = h - 6, thumbH = Math.max(6, trackH * shown / found.size());
			int thumbBottom = top + 3 + trackH - (trackH - thumbH) * first / (found.size() - shown);
			fill(x + w - 8, trackTop, 4, trackH, INNER);
			fill(x + w - 8, thumbBottom - thumbH, 4, thumbH, EDGE);
		}
		listX = x;
		listW = w;
		listBottom = bottom;
		listRow = row;
		listFirst = first;
		listRows = shown;
	}

	/** The mouse is over the command list. */
	static boolean overList() {
		return listAt(Mouse.lastMouseX, Mouse.lastMouseY);
	}

	/** x, y is on the command list (the phone: a tap there with the keyboard up is the list's, not a dismissal). */
	public static boolean listAt(int x, int y) {
		return listW > 0 && x >= listX && x < listX + listW && y >= listBottom - 3 - listRows * listRow - 3 && y < listBottom;
	}

	/** Over the list, the game's menu has nothing to offer: its left click is the list's. */
	public static void menu() {
		if (!overList() || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		while (MiniMenu.size > 1) {
			AcademyMenu.remove(MiniMenu.size - 1);
		}
	}

	/** A click (a tap on the phone) on a row takes its command. */
	public static void click() {
		if (listW == 0 || Mouse.clickButton != 1 || Mouse.clickTime == handledClick) {
			return;
		}
		int at = rowAt(Mouse.clickX, Mouse.clickY);
		java.util.List<String[]> found = matches(input());
		if (at < 0 || at >= found.size()) {
			return;
		}
		handledClick = Mouse.clickTime;
		take(found.get(at));
	}

	/** The pause-button components (dialogue options, "Click here to continue") of whatever dialogue is open. */
	/** Dialogue options to show in a highlight colour (the quest helper's), by their text; empty: none. */
	public static volatile java.util.List<String> highlightOptions = java.util.Collections.emptyList();
	public static volatile int highlightColour = 0x0000ff;
	private static final java.util.Map<Component, Integer> recoloured = new java.util.HashMap<>();

	/** Every frame before the interfaces draw: the options the quest helper names, in its colour (others as they were). */
	public static void highlightDialogue() {
		Component[] buttons = dialogueButtons();
		java.util.Set<Component> now = new java.util.HashSet<>();
		java.util.List<String> want = highlightOptions;
		if (buttons != null && !want.isEmpty()) {
			for (Component c : buttons) {
				String text = c.text == null ? "" : c.text.toString().replaceAll("<[^>]*>", "").trim();
				for (String w : want) {
					if (!text.isEmpty() && text.equalsIgnoreCase(w.trim())) {
						recoloured.putIfAbsent(c, c.color);
						c.color = highlightColour;
						now.add(c);
					}
				}
			}
		}
		for (java.util.Iterator<java.util.Map.Entry<Component, Integer>> it = recoloured.entrySet().iterator(); it.hasNext(); ) {
			java.util.Map.Entry<Component, Integer> e = it.next();
			if (!now.contains(e.getKey())) {
				e.getKey().color = e.getValue();
				it.remove();
			}
		}
	}

	private static Component[] dialogueButtons() {
		for (int slot : CHAT_SLOTS) {
			ComponentPointer ptr = (ComponentPointer) InterfaceList.openInterfaces.get((CHATTOP << 16) | slot);
			if (ptr == null || !InterfaceList.load(ptr.interfaceId)) {
				continue;
			}
			Component[] all = InterfaceList.components[ptr.interfaceId];
			if (all == null) {
				continue;
			}
			int count = 0;
			for (Component c : all) {
				if (c != null && !c.hidden && InterfaceList.getServerActiveProperties(c).isResumePauseButtonEnabled()) {
					count++;
				}
			}
			if (count == 0) {
				continue;
			}
			Component[] buttons = new Component[count];
			count = 0;
			for (Component c : all) {
				if (c != null && !c.hidden && InterfaceList.getServerActiveProperties(c).isResumePauseButtonEnabled()) {
					buttons[count++] = c;
				}
			}
			return buttons;
		}
		return null;
	}

	/** Click dialogue option `index`, or with `single` the one continue button; true when a click was sent. */
	private static boolean clickDialogue(int index, boolean single) {
		Component[] buttons = dialogueButtons();
		if (buttons == null || Cs1ScriptRunner.pleaseWaitComponent != null) {
			return false;
		}
		if (single ? buttons.length != 1 : index >= buttons.length) {
			return false;
		}
		Component c = buttons[single ? 0 : index];
		press.accept(c);
		Cs1ScriptRunner.pleaseWaitComponent = c;
		return true;
	}

	/** A window is open in the game view: a modal sub-interface of the top-level interface (not the chat box's or a tab's). */
	static boolean mainInterfaceOpen() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.type == 0 && (int) (p.key >>> 16) == InterfaceList.topLevelInterface) {
				return true;
			}
		}
		return false;
	}

	/** 530's Report Abuse window: the offender's name is typed into it, as into a prompt (letters went nowhere before). */
	private static final int REPORT_ABUSE = 553;

	private static boolean reportOpen() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == REPORT_ABUSE) {
				return true;
			}
		}
		return false;
	}

	/** The chat box's search box (OBJDIALOG): the GE's item search. */
	private static final int OBJ_DIALOG = 389;
	/**
	 * 530's search waits for typing to stop: each key that changes the text sets this varc to 50 (script 574, the box's
	 * onKey) and the box's timer (575) counts it down a client cycle at a time, searching at 0 (576), a second after the
	 * last key. OSRS searches on each key.
	 */
	private static final int VARC_SEARCH_DELAY = 81;

	/** Before the loop's keys and timers: a search waiting on the countdown runs on this cycle's timer. */
	static void searchNow() {
		if (VarcDomain.varcs[VARC_SEARCH_DELAY] > 1 && objDialogOpen()) {
			VarcDomain.varcs[VARC_SEARCH_DELAY] = 1;
		}
	}

	private static boolean objDialogOpen() {
		for (int slot : CHAT_SLOTS) {
			ComponentPointer ptr = (ComponentPointer) InterfaceList.openInterfaces.get((CHATTOP << 16) | slot);
			if (ptr != null && ptr.interfaceId == OBJ_DIALOG) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A server input prompt is showing in the chat box: its title component ("Enter amount:" ...) is visible, or the
	 * item search is open.
	 */
	/** A chat-box prompt ("Enter amount:" and friends) is taking typing. */
	static boolean promptOpen() {
		return inputPromptOpen();
	}

	private static boolean inputPromptOpen() {
		if (objDialogOpen() || reportOpen()) {
			return true;
		}
		Component[] all = InterfaceList.components != null && InterfaceList.components.length > CHATTOP ? InterfaceList.components[CHATTOP] : null;
		if (all == null) {
			return false;
		}
		// the prompt's layer, hidden but while a prompt is up; its title is the server's to word ("Guess a letter:",
		// "How many coins?"), so the title's text says nothing about whether one is open
		return all.length > PROMPT_LAYER && all[PROMPT_LAYER] != null && shown(all[PROMPT_LAYER], all);
	}

	/**
	 * The component and every layer it sits in are showing. A closed prompt hides its layer (752:3) and leaves its
	 * title ("Enter amount:") unhidden in it; counting that title kept a prompt "open" for good, every key went to the
	 * chat box as 530's always-typing chat and the line never went back to Press Enter to Chat.
	 */
	private static boolean shown(Component c, Component[] all) {
		while (!c.hidden) {
			if (c.overlayer == -1) {
				return true;
			}
			c = all[c.overlayer & 0xFFFF];
		}
		return false;
	}

	/**
	 * The chat input line ("name<img=3>: text"): the speech bubble is the quick chat button, drawn as an inline
	 * image by the chat script, and the line's click hooks open quick chat. Both go, every time the script sets the line.
	 */
	public static JagString rewriteText(Component component, JagString text) {
		if (text == null || text.length() < 8) {
			return text;
		}
		String s = text.toString();
		int at = s.indexOf("<img=3>:");
		if (at < 0) {
			return text;
		}
		component.onClickRepeat = null;
		component.onRelease = null;
		component.onHold = null;
		String line = s.substring(0, at) + s.substring(at + 7);
		if (!typing && !inputPromptOpen()) {
			// OSRS's idle line: the name, then the prompt where the typed text would be
			int colon = line.indexOf(": ");
			if (colon > 0) {
				line = line.substring(0, colon + 2) + "<col=0000ff>Press Enter to Chat...";
			}
		}
		return JagString.of(line);
	}

	/**
	 * 530's ways into quick chat, as its options name them: the chat box's buttons, a friend's row, a private message's
	 * line. Not any option with "quick" in it: Create Gatestone's Quick-cast and the ring of kinship's Quick-switch hid
	 * their buttons at the first hover.
	 */
	private static final String[] QUICK_CHAT = {"quick chat", "quick message", "quick response"};

	private static boolean quickChat(JagString option) {
		if (option == null) {
			return false;
		}
		String s = option.toString().toLowerCase();
		for (String q : QUICK_CHAT) {
			if (s.contains(q)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A quick chat button: no menu entries, and hidden. A component with other options too (a friend's row: Message,
	 * Quick Message, Delete) stays, and loses only its quick chat options.
	 */
	public static boolean isQuickChatButton(Component component) {
		if (quickChat(component.option)) {
			component.hidden = true;
			return true;
		}
		if (component.ops == null) {
			return false;
		}
		boolean quick = false, other = false;
		for (JagString op : component.ops) {
			if (quickChat(op)) {
				quick = true;
			} else if (op != null && op.trim().length() > 0) {
				other = true;
			}
		}
		if (quick && !other) {
			component.hidden = true;
			return true;
		}
		if (quick) {
			for (int i = 0; i < component.ops.length; i++) {
				if (quickChat(component.ops[i])) {
					component.ops[i] = null; // the other options keep their numbers
				}
			}
		}
		return false;
	}

	private AcademyChat() {
	}

	/** The chat box (137): its quick chat panel, whose "Close Quick Chat" button's layer is the panel, and the chat under it. */
	private static final int CHATBOX = 137;
	private static Component quickChatPanel, chatPanel;

	/** Called when an interface's components are decoded: every quick chat button of the chat box goes, for good. */
	public static void loaded(int id) {
		if (id != CHATBOX || InterfaceList.components[id] == null) {
			return;
		}
		quickChatPanel = chatPanel = null;
		Component[] all = InterfaceList.components[id];
		for (Component c : all) {
			if (c != null && c.ops != null && c.ops.length > 0 && c.ops[0] != null && c.ops[0].toString().equalsIgnoreCase("Close Quick Chat") && c.overlayer != -1) {
				quickChatPanel = all[c.overlayer & 0xFFFF]; // the Close button's layer is the panel
			}
			if (c != null && isQuickChatButton(c)) {
				c.ops = null; // no option left to open it, whatever shows the button
				c.option = null;
			}
		}
		if (quickChatPanel != null && quickChatPanel.overlayer == -1) {
			for (Component c : all) {
				if (c != null && c != quickChatPanel && c.overlayer == -1 && c.type == 0) {
					chatPanel = c; // the chat box's other root layer: the chat itself
				}
			}
		}
	}

	private static final int BACKGROUND = 1; // 752:1, the chat window's background

	/**
	 * Every frame: the chat window takes the clicks on it, as OSRS's does (530's let them through to the ground, and the
	 * player walked), while its parchment is drawn: the phone's chat without one is part of the view. And if a script
	 * shows the quick chat panel, the chat box goes back to the chat.
	 */
	public static void update() {
		Component[] window = InterfaceList.components.length > CHATTOP ? InterfaceList.components[CHATTOP] : null;
		if (window != null && window[0] != null && window[BACKGROUND] != null) {
			window[0].noClickThrough = !window[BACKGROUND].hidden;
		}
		if (quickChatPanel != null && !quickChatPanel.hidden) {
			quickChatPanel.hidden = true;
			InterfaceList.redraw(quickChatPanel);
			if (chatPanel != null && chatPanel.hidden) {
				chatPanel.hidden = false;
				InterfaceList.redraw(chatPanel);
			}
		}
	}

	/** The keyboard is someone's typing: the chat line (or Enter to Chat off), a chat-box prompt, a RuneLite prompt, the co-pilot's box or All Settings' search. */
	public static boolean keyboardTaken() {
		return typing || !enterChat || inputPromptOpen() || AcademyPrompt.isOpen() || AcademyCopilot.typing || AcademySettings.open || AcademyWorldMap.typing();
	}

	/** The open dialogue's buttons: 0 none, 1 a continue, more an option list. */
	public static int dialogueButtonCount() {
		Component[] buttons = dialogueButtons();
		return buttons == null ? 0 : buttons.length;
	}

	/** Marks a co-pilot line's continuation in the chat (draws nothing; styleLine colours what follows). */
	static final String COPILOT_MORE = "<col=000000></col>";
	/** The width of a chat line's text: 137's lines are 484 wide in p12. */
	private static final int CHAT_WIDTH = 480;

	/** Chat.add: a co-pilot message wider than a chat line goes in as its lines, as many as it needs; true when it did. */
	public static boolean addWrapped(int type, JagString message) {
		if (type != 0 || message == null || Fonts.p12Full == null || !message.toString().startsWith(COPILOT)) {
			return false;
		}
		java.util.List<String> lines = wrap(message.toString(), CHAT_WIDTH, s -> Fonts.p12Full.getStringWidth(JagString.of(s)));
		if (lines.size() < 2) {
			return false;
		}
		for (int i = 0; i < lines.size(); i++) {
			Chat.add(JagString.EMPTY, 0, JagString.of(i == 0 ? lines.get(i) : COPILOT_MORE + lines.get(i)));
		}
		return true;
	}

	/** [text] in lines at most [width] wide by [measure], broken between words (a word wider than a line has one alone). */
	static java.util.List<String> wrap(String text, int width, java.util.function.ToIntFunction<String> measure) {
		java.util.List<String> lines = new java.util.ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			if (line.length() > 0 && measure.applyAsInt(line + " " + word) > width) {
				lines.add(line.toString());
				line.setLength(0);
			}
			if (line.length() > 0) {
				line.append(' ');
			}
			line.append(word);
		}
		if (line.length() > 0) {
			lines.add(line.toString());
		}
		return lines;
	}
}
