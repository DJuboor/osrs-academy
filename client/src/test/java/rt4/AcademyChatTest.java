package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class AcademyChatTest {
	@Test
	public void longLinesWrapBetweenWordsAcrossAsManyLinesAsNeeded() {
		// 6 pixels a character: 30 characters a line
		List<String> lines = AcademyChat.wrap("Co-pilot: the agent walks to the bank, deposits the ore and walks back to the mine", 180, s -> 6 * s.length());
		assertEquals(Arrays.asList("Co-pilot: the agent walks to", "the bank, deposits the ore and", "walks back to the mine"), lines);
		assertTrue(lines.stream().allMatch(l -> 6 * l.length() <= 180));
		assertEquals(Arrays.asList("Co-pilot: ok"), AcademyChat.wrap("Co-pilot: ok", 180, s -> 6 * s.length()));
		assertEquals("a word wider than a line has one alone", Arrays.asList("x", "yyyyyyyyyy", "z"), AcademyChat.wrap("x yyyyyyyyyy z", 30, s -> 6 * s.length()));
	}

	@Test
	public void continuationLinesTakeTheCopilotsColour() {
		Component line = new Component();
		line.id = 137 << 16 | 58;
		String styled = AcademyChat.styleLine(line, JagString.of(AcademyChat.COPILOT_MORE + "and walks back")).toString();
		assertEquals("<col=" + String.format("%06x", AcademyChat.copilotColour) + ">and walks back", styled);
	}

	private static void open(int parent, int slot, int id, int type) {
		ComponentPointer p = new ComponentPointer();
		p.interfaceId = id;
		p.type = type;
		InterfaceList.openInterfaces.put(p, (long) parent << 16 | slot);
	}

	@Test
	public void escClosesOnlyAWindowInTheGameView() {
		HashTable saved = InterfaceList.openInterfaces;
		int top = InterfaceList.topLevelInterface;
		try {
			InterfaceList.openInterfaces = new HashTable(8);
			InterfaceList.topLevelInterface = 746;
			open(746, 70, 752, 1); // the chat box
			open(746, 87, 149, 1); // the inventory tab
			open(752, 12, 241, 0); // a dialogue in the chat box
			assertFalse("the chat box, a tab and a dialogue are no window to close", AcademyChat.mainInterfaceOpen());
			open(746, 6, 105, 0); // the Grand Exchange in the game view
			assertTrue(AcademyChat.mainInterfaceOpen());
		} finally {
			InterfaceList.openInterfaces = saved;
			InterfaceList.topLevelInterface = top;
		}
	}

	@Test
	public void theItemSearchRunsOnTheNextCycleNotASecondAfterTyping() {
		HashTable saved = InterfaceList.openInterfaces;
		try {
			InterfaceList.openInterfaces = new HashTable(8);
			VarcDomain.varcs[81] = 50; // a key in the chat box: 530's countdown to the search
			AcademyChat.searchNow();
			assertEquals("no item search open: the countdown is someone else's", 50, VarcDomain.varcs[81]);
			open(752, 12, 389, 0); // the Grand Exchange's item search
			AcademyChat.searchNow();
			assertEquals(1, VarcDomain.varcs[81]);
		} finally {
			InterfaceList.openInterfaces = saved;
			VarcDomain.varcs[81] = 0;
		}
	}
	private static final int ENTER = Keyboard.KEY_ENTER, ESC = 13;

	/** One key through the chat filter, as a client loop would; true when it went on to the chat box. */
	private static boolean press(int code, int c) {
		InterfaceList.keyCodes[0] = code;
		InterfaceList.keyChars[0] = c;
		InterfaceList.keyQueueSize = 1;
		AcademyChat.filterKeys();
		return InterfaceList.keyQueueSize == 1;
	}

	private static void type(String text) {
		for (char ch : text.toCharArray()) {
			assertTrue(press(0, ch));
		}
		VarcDomain.varcstrs[1] = JagString.of(text); // what the chat script made of those keys
	}

	@Test
	public void sendingEscapeAndAnEmptyEnterAllLeaveTheChatLine() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[800][];
			Component layer = new Component(), title = new Component();
			layer.hidden = true; // a prompt that has closed: its layer hidden, its title left as it was
			title.overlayer = 752 << 16 | 3;
			title.text = JagString.of("Guess a letter:"); // the server words it: a prompt is known by its layer, 752:3
			InterfaceList.components[752] = new Component[] {null, null, null, layer, title};
			AcademyChat.typing = false;
			VarcDomain.varcstrs[1] = JagString.EMPTY;

			assertFalse("Enter opens the line, nothing else", press(ENTER, 10));
			assertTrue(AcademyChat.typing);
			type("hello");
			assertTrue("Enter sends the line", press(ENTER, 10));
			assertFalse(AcademyChat.typing);
			VarcDomain.varcstrs[1] = JagString.EMPTY;

			press(ENTER, 10);
			type("abc");
			assertFalse("Esc cancels the line", press(ESC, 27));
			assertFalse(AcademyChat.typing);

			press(ENTER, 10);
			assertFalse("Enter on an empty line sends nothing", press(ENTER, 10));
			assertFalse(AcademyChat.typing);

			layer.hidden = false; // a prompt showing takes the keys as typed
			assertTrue(press(ENTER, 10));
			assertFalse(AcademyChat.typing);
		} finally {
			InterfaceList.components = saved;
			AcademyChat.typing = false;
			InterfaceList.keyQueueSize = 0;
			VarcDomain.varcstrs[1] = null;
		}
	}

	/** With the chat line left open (an Enter) behind a dialogue, space still continues it and types nothing. */
	@Test
	public void spaceContinuesADialogueOverAnOpenChatLine() {
		HashTable savedOpen = InterfaceList.openInterfaces;
		Component[][] savedComponents = InterfaceList.components;
		boolean[] savedLoaded = InterfaceList.interfaceLoaded;
		java.util.function.Consumer<Component> savedPress = AcademyChat.press;
		int space = 83; // the client's code for the space bar
		try {
			InterfaceList.openInterfaces = new HashTable(8);
			InterfaceList.components = new Component[1000][];
			InterfaceList.interfaceLoaded = new boolean[1000];
			Component next = new Component();
			next.properties = new ServerActiveProperties(1, -1); // a resume-pause button: Click here to continue
			InterfaceList.components[241] = new Component[] {next};
			InterfaceList.interfaceLoaded[241] = true;
			java.util.List<Component> pressed = new java.util.ArrayList<>();
			AcademyChat.press = pressed::add;
			AcademyChat.typing = true; // Enter was pressed at some point: the line is open
			assertTrue("no dialogue: the space is the chat line's", press(space, ' '));
			open(752, 12, 241, 0); // an NPC's line in the chat box, over the chat line
			assertFalse("the space is the dialogue's, not typed", press(space, ' '));
			assertEquals(java.util.Collections.singletonList(next), pressed);
			assertTrue("the line is as it was once the dialogue ends", AcademyChat.typing);
		} finally {
			InterfaceList.openInterfaces = savedOpen;
			InterfaceList.components = savedComponents;
			InterfaceList.interfaceLoaded = savedLoaded;
			AcademyChat.press = savedPress;
			AcademyChat.typing = false;
			Cs1ScriptRunner.pleaseWaitComponent = null;
			InterfaceList.keyQueueSize = 0;
		}
	}

	@Test
	public void aLogoutLeavesTheChatLine() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[800][];
			AcademyChat.typing = false;
			press(ENTER, 10);
			type("half a line");
			assertTrue(AcademyChat.typing);
			AcademyChat.loggedOut();
			assertFalse("the next login starts at Press Enter to Chat", AcademyChat.typing);
			assertEquals("with nothing left on the line", "", VarcDomain.varcstrs[1].toString());
			assertFalse("and its first Enter opens the line, sending nothing", press(ENTER, 10));
			assertTrue(AcademyChat.typing);
		} finally {
			InterfaceList.components = saved;
			AcademyChat.typing = false;
			InterfaceList.keyQueueSize = 0;
			VarcDomain.varcstrs[1] = null;
		}
	}

	@Test
	public void theReportAbuseWindowTakesTheNameTyped() {
		HashTable saved = InterfaceList.openInterfaces;
		Component[][] savedComponents = InterfaceList.components;
		try {
			InterfaceList.openInterfaces = new HashTable(8);
			// a table of its own: after a test that built the bank (AcademyBankPresetsTest) the key filter asks the bank's
			// presets whether their search is typing, and they look their bank up in this table, null in a new JVM
			InterfaceList.components = new Component[800][];
			AcademyChat.typing = false;
			assertFalse("no window: a letter goes nowhere", press(0, 'l'));
			open(746, 6, 553, 0); // Report Abuse in the game view
			assertTrue("its name box gets the letter", press(0, 'l'));
			assertFalse(AcademyChat.typing);
		} finally {
			InterfaceList.openInterfaces = saved;
			InterfaceList.components = savedComponents;
			InterfaceList.keyQueueSize = 0;
		}
	}

	@Test
	public void upAndDownWalkTheLinesSentAndCtrlVPastes() {
		Component[][] saved = InterfaceList.components;
		java.util.function.Supplier<String> clip = AcademyChat.clipboard;
		java.util.function.Consumer<String> copy = AcademyChat.copy;
		String[] copied = {null};
		try {
			InterfaceList.components = new Component[800][];
			AcademyChat.history.clear();
			AcademyChat.typing = false;
			VarcDomain.varcstrs[1] = JagString.EMPTY;
			for (String line : new String[] {"first", "second"}) {
				press(ENTER, 10);
				type(line);
				press(ENTER, 10);
				VarcDomain.varcstrs[1] = JagString.EMPTY; // the script clears the line it sent
			}
			press(ENTER, 10);
			assertFalse("Up stays out of the chat script", press(Keyboard.KEY_UP, -1));
			assertEquals("second", VarcDomain.varcstrs[1].toString());
			press(Keyboard.KEY_UP, -1);
			press(Keyboard.KEY_UP, -1); // already the oldest
			assertEquals("first", VarcDomain.varcstrs[1].toString());
			press(Keyboard.KEY_DOWN, -1);
			assertEquals("second", VarcDomain.varcstrs[1].toString());
			press(Keyboard.KEY_DOWN, -1);
			assertEquals("past the newest, an empty line", "", VarcDomain.varcstrs[1].toString());

			AcademyChat.clipboard = () -> "::item 16300\n1";
			AcademyChat.copy = text -> copied[0] = text;
			Keyboard.pressedKeys[Keyboard.KEY_CTRL] = true;
			assertFalse(press(67, -1)); // V's press pastes
			assertFalse("and its typed character goes nowhere", press(0, 22));
			assertEquals("::item 16300 1", VarcDomain.varcstrs[1].toString());
			assertFalse(press(66, -1));
			assertEquals("::item 16300 1", copied[0]);
			Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
		} finally {
			InterfaceList.components = saved;
			AcademyChat.clipboard = clip;
			AcademyChat.copy = copy;
			AcademyChat.history.clear();
			AcademyChat.typing = false;
			Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
			InterfaceList.keyQueueSize = 0;
			VarcDomain.varcstrs[1] = null;
		}
	}

	@Test
	public void aSetupCodeIsCopiedAndPastesIntoItsPrompt() {
		Component[][] saved = InterfaceList.components;
		java.util.function.Supplier<String> clip = AcademyChat.clipboard;
		java.util.function.Consumer<String> copy = AcademyChat.copy;
		String[] copied = {null};
		try {
			AcademyChat.copy = text -> copied[0] = text;
			AcademyChat.clipboard = () -> copied[0] + "\n";
			JagString line = JagString.of("Setup code ABCDEFGH23 lasts 30 minutes on this world.");
			assertEquals("another player's words copy nothing", line, AcademyChat.setupCode(2, line));
			assertEquals(null, copied[0]);
			assertEquals("Setup code ABCDEFGH23 copied: lasts 30 minutes on this world.", AcademyChat.setupCode(0, line).toString());
			assertEquals("ABCDEFGH23", copied[0]);

			InterfaceList.components = new Component[800][];
			Component layer = new Component(), title = new Component();
			title.overlayer = 752 << 16 | 3;
			InterfaceList.components[752] = new Component[] {null, null, null, layer, title};
			Keyboard.pressedKeys[Keyboard.KEY_CTRL] = true;
			press(67, -1); // V's press
			StringBuilder typed = new StringBuilder();
			for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
				typed.append((char) InterfaceList.keyChars[i]);
			}
			assertEquals("the prompt gets the code as typed keys", "ABCDEFGH23", typed.toString());
			assertFalse("and not V's own character", press(0, 22));
		} finally {
			InterfaceList.components = saved;
			AcademyChat.clipboard = clip;
			AcademyChat.copy = copy;
			Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
			InterfaceList.keyQueueSize = 0;
		}
	}

	@Test
	public void tabCompletesAChannelCommandThenAFriendsName() {
		Component[][] saved = InterfaceList.components;
		int friends = FriendsList.size;
		JagString friend = FriendsList.usernames[0];
		try {
			InterfaceList.components = new Component[800][];
			AcademyChat.typing = false;
			VarcDomain.varcstrs[1] = JagString.EMPTY;
			FriendsList.size = 1;
			FriendsList.usernames[0] = JagString.of("Bob Smith");
			press(0, '/');
			type("/pri");
			assertFalse("Tab stays out of the chat script", press(80, 9));
			assertEquals("/private ", VarcDomain.varcstrs[1].toString());
			type("/private bo");
			press(80, 9);
			assertEquals("the friend's name, its space as _", "/private Bob_Smith ", VarcDomain.varcstrs[1].toString());
			type("/private Bob_Smith hel");
			press(80, 9);
			assertEquals("the message is left be", "/private Bob_Smith hel", VarcDomain.varcstrs[1].toString());
			type("/cl");
			press(80, 9);
			assertEquals("/clan ", VarcDomain.varcstrs[1].toString());
		} finally {
			InterfaceList.components = saved;
			FriendsList.size = friends;
			FriendsList.usernames[0] = friend;
			AcademyChat.typing = false;
			InterfaceList.keyQueueSize = 0;
			VarcDomain.varcstrs[1] = null;
		}
	}

	/** /copilot is the co-pilot's command in the list and /help; /mcp, its old name, still runs it but is not listed. */
	@Test
	public void copilotIsListedAndMcpIsItsHiddenOldName() {
		Component[][] saved = InterfaceList.components;
		java.util.function.Consumer<String> send = AcademyChat.send, say = AcademyChat.say;
		List<String> sent = new java.util.ArrayList<>(), said = new java.util.ArrayList<>();
		try {
			InterfaceList.components = new Component[800][];
			AcademyChat.send = sent::add;
			AcademyChat.say = said::add;
			assertEquals("copilot", AcademyChat.matches("/cop").get(0)[0]);
			assertTrue(AcademyChat.matches("/mcp").isEmpty());
			assertTrue(AcademyChat.runCommand("/mcp chop some logs"));
			assertTrue(AcademyChat.runCommand("/copilot stop"));
			assertEquals(Arrays.asList("::copilot chop some logs", "::copilot stop"), sent);
			AcademyChat.runCommand("/help");
			assertTrue(said.toString(), said.contains("<col=0000ff>/copilot (goal or message)</col> - hand the controls to your co-pilot, or tell it something"));
			assertFalse(said.toString(), said.toString().contains("/mcp"));
		} finally {
			InterfaceList.components = saved;
			AcademyChat.send = send;
			AcademyChat.say = say;
			VarcDomain.varcstrs[1] = null;
		}
	}

	@Test
	public void slashCommandsRunPickAndNeverReachPublicChat() {
		Component[][] saved = InterfaceList.components;
		java.util.function.Consumer<String> send = AcademyChat.send, say = AcademyChat.say;
		java.util.function.BooleanSupplier clan = AcademyChat.inClan;
		List<String> sent = new java.util.ArrayList<>(), said = new java.util.ArrayList<>();
		boolean[] inClan = {false};
		try {
			InterfaceList.components = new Component[800][];
			AcademyChat.send = sent::add;
			AcademyChat.say = said::add;
			AcademyChat.inClan = () -> inClan[0];
			AcademyChat.typing = false;
			VarcDomain.varcstrs[1] = JagString.EMPTY;

			// a world command goes to the world as "/name", Cheat's "::" in front
			press(0, '/');
			type("/bankprivacy");
			assertFalse("a command is not chat", press(ENTER, 10));
			assertEquals(Arrays.asList("::/bankprivacy"), sent);
			assertFalse(AcademyChat.typing);

			// a name half typed: Enter takes the highlighted command, the first that matches
			press(0, '/');
			type("/grou");
			assertTrue(AcademyChat.listShown());
			assertFalse(press(ENTER, 10));
			assertEquals("::/groupfinder", sent.get(1));

			// one with arguments waits for them on the line; the co-pilot's go as ::copilot
			press(0, '/');
			type("/wik");
			press(ENTER, 10);
			assertTrue(AcademyChat.typing);
			assertEquals("/wiki ", VarcDomain.varcstrs[1].toString());
			AcademyChat.typing = false;
			press(0, '/');
			type("/copilot chop some logs");
			press(ENTER, 10);
			assertEquals("::copilot chop some logs", sent.get(2));

			// Up and Down move the highlight while the list shows; Esc closes the list, then the line
			press(0, '/');
			type("/copilot s");
			assertEquals(3, AcademyChat.matches("/copilot s").size()); // the goal itself, status, stop
			assertFalse(press(Keyboard.KEY_UP, -1));
			press(Keyboard.KEY_UP, -1);
			press(ENTER, 10);
			assertEquals("::copilot stop", sent.get(3));
			press(0, '/');
			type("/zo");
			assertFalse(press(ESC, 27));
			assertTrue("Esc closed the list, not the line", AcademyChat.typing);
			assertFalse(AcademyChat.listShown());
			press(ESC, 27);
			assertFalse(AcademyChat.typing);

			// an unknown command outside a clan channel goes nowhere; in one it is the channel's chat, as 530 had it
			press(0, '/');
			type("/xyz hi");
			assertFalse(press(ENTER, 10));
			assertEquals("Unknown command: /xyz (try /help)", said.get(said.size() - 1));
			assertEquals(4, sent.size());
			inClan[0] = true;
			press(0, '/');
			type("/xyz hi");
			assertTrue("to the chat script, which sends it to the channel", press(ENTER, 10));
			press(0, '/');
			type("/hello everyone");
			assertTrue("a clan line is still a clan line", press(ENTER, 10));
			assertEquals(4, sent.size());

			// the channel commands say the line as typed, case and all, in the channel they name
			// (and the OSRS habits /c, /p and /r run as /clan, /all and /reply)
			for (String line : new String[] {"/clan Meet at Varrock", "/all Selling logs", "/private Bob_Smith hi there", "/reply on my way", "/c Meet", "/p Logs", "/r ok"}) {
				press(0, '/');
				type(line);
				assertFalse(line, press(ENTER, 10));
			}
			assertEquals(Arrays.asList("::/clan Meet at Varrock", "::/all Selling logs", "::/private Bob_Smith hi there", "::/reply on my way",
				"::/clan Meet", "::/all Logs", "::/reply ok"), sent.subList(4, 11));
			// "/clan" typed whole waits for its message, as a picked command with arguments does
			press(0, '/');
			type("/clan");
			press(ENTER, 10);
			assertEquals("/clan ", VarcDomain.varcstrs[1].toString());
			AcademyChat.typing = false;

			// /help lists every command, chat, game and co-pilot apart; a command word runs in a clan channel too
			said.clear();
			press(0, '/');
			type("/help");
			assertFalse("run, not said in the channel", press(ENTER, 10));
			assertEquals(AcademyChat.commands().length + 3, said.size());
			assertTrue(said.get(0).endsWith("Chat commands:"));
			assertTrue(said.stream().anyMatch(l -> l.endsWith("Game commands:")));
			assertTrue(said.stream().anyMatch(l -> l.endsWith("Co-pilot commands:")));
			assertTrue(said.stream().anyMatch(l -> l.contains("/bankprivacy")));
		} finally {
			InterfaceList.components = saved;
			AcademyChat.send = send;
			AcademyChat.say = say;
			AcademyChat.inClan = clan;
			AcademyChat.typing = false;
			InterfaceList.keyQueueSize = 0;
			VarcDomain.varcstrs[1] = null;
		}
	}
}
