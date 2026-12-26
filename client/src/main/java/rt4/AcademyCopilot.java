package rt4;

/**
 * academy: the co-pilot tab, after LostCity's (archive/LostCity .../lab/ui/LabCopilot.ts): the state, Pause / Resume /
 * Stop, and one large goal area. The goal area shows the running goal; changing it and pressing Update changes the
 * task's goal, and with nothing running it is the goal Run starts. Clicking it gives it the keyboard (cursor, Home,
 * End, Backspace, Delete, Ctrl+V; Ctrl+Enter runs, Esc leaves). Saved goals list each in two lines; clicking one
 * opens it to read, change, save or run, and x forgets it.
 *
 * It reads GET /api/copilot/panel?player= from the world's agent layer (port 7790 + world) and acts only through the
 * player's own connection, as ::copilot commands (the tab's own start with #: #save, #start n, #forget n, #edit n text,
 * #goal text). The tab sits in the Ignore list's place (AcademySidePanel puts it in the bottom row); its panel is drawn
 * over the side panel and takes that area's clicks and keys. A dot under the buttons says whether a co-pilot can run
 * now (GET /api/copilot/health, every ten seconds while the tab shows).
 *
 * Connect is for the player's own AI: any AI client that speaks MCP (Claude, ChatGPT, Cursor, a local model's runner) plays
 * this character through the world's /mcp: the AI client opens the world's sign-in page in the browser the first time
 * (platform.accounts.OAuth on the server), so nothing secret is copied. The view is self-contained (nothing on it opens
 * a page): it copies each AI app's setup (Claude Code's line, the /mcp address, Cursor's JSON, the uvx line that runs
 * the player's own model), takes the code a machine's terminal shows and, once the world has said what that machine is
 * and where it signed in from, approves or denies it, and lists the connected AIs with Disconnect
 * (POST /api/devices/approve with check, then approve or deny; /api/mcp-token/revoke; signed with this login's secret).
 * While that AI is connected the goals run here go to it, and the dot says so.
 */
public final class AcademyCopilot {
	private static final int RESIZABLE = 746;
	private static final int TAB_SELECTED = 1030; // a tab button's sprite while its tab is shown
	public static final int ICON = 39001; // sprites/sprites.json: academy/copilot.png, a ship's wheel
	private static final int[] IGNORE = {50, 65}; // the Ignore list's button and icon
	private static final int IGNORE_LIST = 551;
	private static final int W = 190, H = 261, GOAL_MAX = 240, POLL_MS = 1500;
	private static final int ORANGE = 0xff981f, WHITE = 0xffffff, MUTED = 0x9f9f9f, GREEN = 0x00ff00, YELLOW = 0xffff00, CYAN = 0x7fd8d8;
	private static final int BOX = 0x554c41, BOX_ON = 0x6e1f17, LIGHT = 0x726451, DARK = 0x2e2b23, FIELD = 0x2a251e, FIELD_EDGE = 0x1a1612, DISABLED = 0x6b5d45;
	private static final int EX = 4, EY = 105, EW = 182, EH = 129; // the editor, in panel coordinates
	private static final int HEALTH_MS = 10_000, RED = 0xff3030;
	// Connect's two columns and its rows' height
	private static final int COL1 = 6, COL2 = 96, COL_W = 88, ROW_H = 20;
	// the faces made from OSRS's pieces (sprites FACE_FIELD, then up to FACES buttons by size and state): its text field
	// (1123-1125) and its stone text button
	private static final int FACE_FIELD = 31820, FACES = 19;
	private static final java.util.Map<Integer, Integer> faces = new java.util.HashMap<>();
	static final String ONLINE = "Co-pilot online", OFFLINE = "Co-pilot offline: its model isn't running";
	static final String OWN = "Your AI is connected", NO_OWN = "No AI here: add yours in Connect";

	/** All Settings: the tab is there at all. */
	public static boolean shown = true;
	/** The tab is on screen: AI play is on (AcademyAiPlay), the setting is on and the player is off Tutorial Island, which teaches 530's own tabs (the Ignore list's among them). */
	static boolean on() {
		return shown && AcademyAiPlay.on() && Player.inTutorialIsland == 0;
	}

	/** The co-pilot tab is the one shown. */
	public static boolean active;
	/** The editor has the keyboard. */
	public static boolean typing;
	private static boolean savedView, aiView;
	/** Connect: what the view last did. */
	private static volatile String ownNote = "";
	static Component tab, icon; // AcademySidePanel lays them out
	private static Component hiddenSelected; // the tab button whose selected look we hid while ours shows
	private static int panelX = -1, panelY = -1;
	private static long handledClick = -1;

	// the panel's data (GET /api/copilot/panel)
	private static volatile Panel data;
	private static volatile String error = "";
	private static volatile long nextPoll;
	private static volatile int refusals;
	private static volatile String sessionKey;
	private static volatile boolean polling;
	/** Whether the co-pilot can run (GET /api/copilot/health); null until the world first says. */
	private static volatile Boolean online;
	private static volatile long nextHealth;
	private static volatile boolean healthPolling;

	static final class Line { long t; String text; }
	static final class Session { String state, goal, status, note, summary; int saved; java.util.List<Line> lines; }
	static final class Saved { String goal, note; long savedAt; Long usedAt; }
	/** A machine's device sign-in, looked up by the code the player typed: [what] it may do once approved, [from] the
	 *  address it began from. */
	static final class Device { String code, machine, what, from; long age; }
	/** A connected AI: kind "player" (the player's own AI app) or a machine's; [connected]: it is calling now. */
	static final class Ai { String id, name, kind, model; boolean connected; }
	static final class Panel { Session session; java.util.List<Saved> saved; boolean dispatcher, own, linked; java.util.List<Ai> ais; }

	// the goal area: the running goal (live) or saved goal n
	private static int editingSaved = -1;
	private static boolean dirty;
	private static String shownGoal;
	private static StringBuilder input = new StringBuilder();
	private static int cursor, editScroll;
	/** Connect's code box: the keyboard is the code's (not the goal's) while [typing]; [looked] the sign-in it named. */
	private static boolean codeTyping;
	private static final StringBuilder code = new StringBuilder();
	private static volatile Device looked;
	private static final java.util.List<int[]> hitBoxes = new java.util.ArrayList<>();
	private static final java.util.List<Runnable> hitActs = new java.util.ArrayList<>();

	// ---- the tab button ----

	/** Called when an interface's components are decoded: our tab button and icon join the follower's slot. */
	public static void loaded(int id) {
		// in the Ignore list's slot (the Ignore list shares the Friends stone: AcademyFriends), with the ship's wheel
		if (id == RESIZABLE) {
			tab = add(id, 40, 297, 0, 33, 36, true);
			icon = add(id, 55, 297, 0, 33, 36, false);
		}
	}

	private static Component add(int id, int layer, int x, int y, int w, int h, boolean button) {
		Component[] old = InterfaceList.components[id];
		if (old == null || old.length <= layer || old[layer] == null) {
			return null;
		}
		Component c = new Component();
		c.if3 = true;
		c.type = 5;
		c.overlayer = (id << 16) | layer;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		if (button) {
			c.ops = new JagString[] {JagString.of("Co-pilot")};
			c.properties = new ServerActiveProperties(1 << 1, -1);
		} else {
			c.spriteId = ICON;
		}
		Component[] all = java.util.Arrays.copyOf(old, old.length + 1);
		c.id = (id << 16) | old.length;
		all[old.length] = c;
		InterfaceList.components[id] = all;
		return c;
	}

	/** A menu entry was chosen: our tab's op (true, handled), or another tab's, which closes ours. */
	public static boolean doAction(int i) {
		int target = MiniMenu.intArgs2[i];
		if (tab != null && target == tab.id) {
			active = true;
			return true;
		}
		String op = MiniMenu.ops[i].toString();
		int group = target >>> 16;
		if (active && group == RESIZABLE && isTabOp(op)) {
			close();
		}
		return false;
	}

	/** The tab's name, for its hotkey. */
	public static final String TAB_NAME = "Co-pilot";

	/** A hotkey opened the tab. */
	static void openTab() {
		if (on()) {
			active = true;
		}
	}

	/** A hotkey opened another tab. */
	static void closeTab() {
		if (active) {
			close();
		}
	}

	private static boolean isTabOp(String op) {
		for (String t : new String[] {"Combat Styles", "Stats", "Quest List", "Inventory", "Worn Equipment", "Prayer List", "Magic Spellbook", "Follower Details", "Friends List", "Ignore List", "Clan Chat", "Options", "Emotes", "Music Player"}) {
			if (t.equals(op)) {
				return true;
			}
		}
		return false;
	}

	private static void close() {
		active = false;
		typing = false;
		if (hiddenSelected != null) {
			hiddenSelected.spriteId = TAB_SELECTED;
			hiddenSelected = null;
		}
	}

	/** Every frame, before the interfaces are drawn: the tab's look, and the panel's clicks. */
	public static void update() {
		if (tab == null || InterfaceList.topLevelInterface != RESIZABLE) {
			return;
		}
		Component[] top = InterfaceList.components[RESIZABLE];
		boolean on = on();
		boolean ignore = !on && ignoreTab();
		for (int i : IGNORE) { // the Ignore list's own tab button is hidden (AcademyFriends clicks it); ours is in its place
			if (top != null && top.length > i && top[i] != null) {
				top[i].hidden = !ignore;
			}
		}
		tab.hidden = icon.hidden = !on;
		if (!on && active) {
			close();
		}
		tab.spriteId = active ? TAB_SELECTED : -1;
		if (active) {
			place();
			// the server's tab keeps its selected look under ours; hide it while ours shows
			for (Component c : top) {
				if (c != null && c != tab && c.spriteId == TAB_SELECTED && c.ops != null && c.ops.length > 0 && c.ops[0] != null && isTabOp(c.ops[0].toString())) {
					hiddenSelected = c;
					c.spriteId = -1;
				}
			}
		}
	}

	/** The world has given the player the Ignore list's tab, which Tutorial Island does at Brother Brace's step. */
	static boolean ignoreTab() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == IGNORE_LIST) {
				return true;
			}
		}
		return false;
	}

	/** The side panel's place on screen: its container (746:77) and the layers above it. */
	private static void place() {
		Component[] all = InterfaceList.components[RESIZABLE];
		int index = 77;
		if (all == null || all.length <= index || all[index] == null) {
			panelX = -1;
			return;
		}
		int x = 0, y = 0;
		for (Component c = all[index]; c != null; c = c.overlayer == -1 ? null : InterfaceList.getComponent(c.overlayer)) {
			x += c.x;
			y += c.y;
		}
		panelX = x;
		panelY = y;
	}

	/** Over the panel while the tab shows: the panel's own menu, nothing of the interface beneath. */
	public static boolean over() {
		return active && panelX >= 0 && Mouse.lastMouseX >= panelX && Mouse.lastMouseX < panelX + W && Mouse.lastMouseY >= panelY && Mouse.lastMouseY < panelY + H;
	}

	/** After the menu is built: over the panel, only Cancel (our clicks are handled in click()). */
	public static void menu() {
		if (!over() || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		while (MiniMenu.size > 1) {
			AcademyMenu.remove(MiniMenu.size - 1);
		}
	}

	/** In the game loop, after the interfaces: a left click on the panel. */
	public static void click() {
		if (!active || Mouse.clickButton != 1 || Mouse.clickTime == handledClick || panelX < 0) {
			return;
		}
		int x = Mouse.clickX - panelX, y = Mouse.clickY - panelY;
		if (x < 0 || y < 0 || x >= W || y >= H) {
			if (typing) {
				typing = false; // a click elsewhere leaves the box
			}
			return;
		}
		handledClick = Mouse.clickTime;
		boolean inEditor = false;
		for (int i = hitBoxes.size() - 1; i >= 0; i--) {
			int[] b = hitBoxes.get(i);
			if (x >= b[0] && y >= b[1] && x < b[0] + b[2] && y < b[1] + b[3]) {
				inEditor = b[4] == 1;
				hitActs.get(i).run();
				break;
			}
		}
		if (!inEditor) {
			typing = false;
		}
	}

	// ---- data ----

	/** Whether to ask now: only while logged in (at the title screen there is no session key and the world would refuse
	 *  every poll; a logout leaves the last player in PlayerList.self), one request at a time, and after refusals in a row
	 *  not before their wait is up. A new login's key asks at once. */
	static boolean due(long now) {
		String key = AcademySession.key();
		if (!java.util.Objects.equals(key, sessionKey)) {
			sessionKey = key;
			refusals = 0;
			nextPoll = 0;
		}
		// a watch asks nothing: the watched character's co-pilot is its player's, and the world refuses the watcher's key
		return client.gameState == 30 && !AcademyWatch.on() && PlayerList.self != null && PlayerList.self.username != null && !polling && now >= nextPoll;
	}

	/** A request's end: the next goes the plain interval after an answer, 2, 4, 8 ... seconds after refusals in a row. */
	static void answered(boolean ok, long now) {
		refusals = ok ? 0 : refusals + 1;
		nextPoll = now + (ok ? POLL_MS : AcademySession.retryAfterMs(refusals));
	}

	private static void poll() {
		if (!due(System.currentTimeMillis())) {
			return;
		}
		polling = true;
		String url = GlobalJsonConfig.agentUrl() + "/api/copilot/panel?player=" + java.net.URLEncoder.encode(PlayerList.self.username.toString().replace('_', ' '));
		new Thread(() -> {
			boolean ok = false;
			try {
				java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
				c.setConnectTimeout(2000);
				c.setReadTimeout(3000);
				AcademySession.signLogin(c); // the key and this login's secret: the key alone travels in the clear
				if (c.getResponseCode() != 200) {
					error = "co-pilot unavailable (" + c.getResponseCode() + ")";
				} else {
					try (java.io.Reader r = new java.io.InputStreamReader(AcademyHttp.capped(c.getInputStream()), "UTF-8")) {
						data = new com.google.gson.Gson().fromJson(r, Panel.class);
						error = "";
						ok = true;
					}
				}
			} catch (Exception e) {
				error = "co-pilot unreachable";
			} finally {
				answered(ok, System.currentTimeMillis());
				polling = false;
			}
		}, "academy-copilot").start();
	}

	/** /api/copilot/health's body: whether the co-pilot is online, or null when the body does not say. */
	static Boolean online(String body) {
		try {
			Object o = new com.google.gson.Gson().fromJson(body, java.util.Map.class).get("online");
			return o instanceof Boolean ? (Boolean) o : null;
		} catch (Exception e) {
			return null;
		}
	}

	/** The status line for [online]. */
	static String status(boolean online) {
		return online ? ONLINE : OFFLINE;
	}

	/** The status line: the player's own AI when it is connected, else the world's co-pilot, else where to connect one. */
	static String status(boolean online, boolean own) {
		return status(online, own, false);
	}

	/** As above; [linked]: the account has an AI set up that is not playing now (it acts only when asked). */
	static String status(boolean online, boolean own, boolean linked) {
		return own ? OWN : linked ? LINKED : online ? ONLINE : NO_OWN;
	}

	static final String LINKED = "Your AI is set up: in its chat, say \"take my goal\"";

	// ---- Connect ----

	/** The Claude Code line that adds the world at [agentUrl] (in place of an earlier setup's: `add` refuses a name it has,
	 *  and the paste then did nothing), then starts Claude Code waiting for this tab's goals: one paste and a goal set here
	 *  runs (an MCP client only acts when asked, so something must be waiting). Claude Code signs in in the browser the
	 *  first time it calls the world. */
	static String claudeCommand(String agentUrl) {
		return "claude mcp remove runescape; claude mcp add --scope user --transport http runescape " + agentUrl + "/mcp"
			+ " && claude \"" + START + "\"";
	}

	static final String START = "Play my RuneScape character as its co-pilot: call copilot_wait, take each goal I set in the game's Co-pilot tab, and keep waiting for the next one until I stop you.";

	/** The world's /mcp address: Claude Desktop's and ChatGPT's custom connector. */
	static String mcpUrl(String agentUrl) {
		return agentUrl + "/mcp";
	}

	/** Cursor's MCP entry for the world. */
	static String cursorJson(String agentUrl) {
		return "{\"mcpServers\":{\"runescape\":{\"url\":\"" + mcpUrl(agentUrl) + "\"}}}";
	}

	/** The line that serves this player's co-pilot requests with their own model (research/agents' osrs-agent). */
	static String ownCommand(String agentUrl) {
		return "uvx --from \"git+https://github.com/DJuboor/osrs-academy#subdirectory=research/agents\" osrs-agent copilot --world " + agentUrl;
	}

	/** A signed-in AI's name: the player's own app's ("Claude"), a machine's with its model ("spark: Qwen3.6-35B"). Whether
	 *  it is calling now is its dot's colour. */
	static String aiLine(Ai a) {
		return "player".equals(a.kind) ? (a.name == null ? "AI" : a.name)
			: (a.name == null ? "A machine" : a.name) + (a.model == null || a.model.isEmpty() ? "" : ": " + a.model);
	}

	/** A device code's request: "spark, from 203.0.113.9, asks to run your agents and be your co-pilot." */
	static String deviceAsk(Device v) {
		return (v.machine == null || v.machine.isEmpty() ? "A machine" : v.machine) + (v.from == null || v.from.isEmpty() ? "" : ", from " + v.from + ",")
			+ " asks to " + (v.what == null || v.what.isEmpty() ? "play your characters" : v.what) + ".";
	}

	/** POST /api/devices/approve with check and the typed code, off the game thread: the sign-in it names in [looked], or the world's
	 *  refusal on the note line. */
	private static void look(String typed) {
		if (acting || PlayerList.self == null || PlayerList.self.username == null) {
			return;
		}
		acting = true;
		java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
		m.put("player", PlayerList.self.username.toString().replace('_', ' '));
		m.put("code", typed);
		m.put("check", true); // what it is: approves nothing
		String json = new com.google.gson.Gson().toJson(m), url = GlobalJsonConfig.agentUrl() + "/api/devices/approve";
		ownNote = "...";
		new Thread(() -> {
			try {
				java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
				c.setConnectTimeout(2000);
				c.setReadTimeout(5000);
				c.setRequestMethod("POST");
				AcademySession.signLogin(c);
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json");
				c.getOutputStream().write(json.getBytes("UTF-8"));
				int status = c.getResponseCode();
				if (status == 200) {
					try (java.io.InputStream in = c.getInputStream()) {
						LookAnswer a = new com.google.gson.Gson().fromJson(AcademyHttp.text(in), LookAnswer.class);
						looked = a == null ? null : a.device;
						ownNote = looked == null ? "The world didn't say: try again." : "";
					}
				} else {
					ownNote = refusal(status, c.getErrorStream());
				}
			} catch (Exception e) {
				ownNote = "The world didn't answer: try again.";
			} finally {
				acting = false;
			}
		}, "academy-copilot-look").start();
	}

	static final class LookAnswer { Device device; }

	/** Puts [text] on the clipboard and [note] on the note line. */
	private static void copy(String text, String note) {
		java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(text);
		java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
		ownNote = note;
	}

	/** A Connect action in flight (one at a time). */
	private static volatile boolean acting;

	/** POSTs [body] and the player to the world's [path], signed with the session key and this login's secret, off the game
	 *  thread: [done] on the note line, or the world's error; then a fresh look soon. */
	private static void act(String path, java.util.Map<String, Object> body, String done) {
		if (acting || PlayerList.self == null || PlayerList.self.username == null) {
			return;
		}
		acting = true;
		java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
		m.put("player", PlayerList.self.username.toString().replace('_', ' '));
		m.putAll(body);
		String json = new com.google.gson.Gson().toJson(m), url = GlobalJsonConfig.agentUrl() + path;
		ownNote = "...";
		new Thread(() -> {
			try {
				java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
				c.setConnectTimeout(2000);
				c.setReadTimeout(5000);
				c.setRequestMethod("POST");
				AcademySession.signLogin(c); // signs with the key too
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json");
				c.getOutputStream().write(json.getBytes("UTF-8"));
				int code = c.getResponseCode();
				ownNote = code == 200 ? done : refusal(code, code < 400 ? c.getInputStream() : c.getErrorStream());
			} catch (Exception e) {
				ownNote = "The world didn't answer: try again.";
			} finally {
				acting = false;
				nextPoll = Math.min(nextPoll, System.currentTimeMillis() + 300);
			}
		}, "academy-copilot-act").start();
	}

	/** A refused action's line: the world's {"error"}, else its status. */
	private static String refusal(int code, java.io.InputStream in) {
		try (java.io.InputStream body = in) {
			Object e = new com.google.gson.Gson().fromJson(AcademyHttp.text(body), java.util.Map.class).get("error");
			if (e instanceof String) {
				return (String) e;
			}
		} catch (Exception ignored) {
		}
		return "Refused (" + code + ")";
	}

	/** While the tab shows, every ten seconds: is the co-pilot online. A failed ask keeps the last answer. */
	private static void pollHealth() {
		long now = System.currentTimeMillis();
		if (healthPolling || now < nextHealth) {
			return;
		}
		healthPolling = true;
		nextHealth = now + HEALTH_MS;
		String url = GlobalJsonConfig.agentUrl() + "/api/copilot/health";
		new Thread(() -> {
			try {
				java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
				c.setConnectTimeout(2000);
				c.setReadTimeout(3000);
				if (c.getResponseCode() == 200) {
					try (java.io.InputStream in = c.getInputStream()) {
						Boolean b = online(AcademyHttp.text(in));
						if (b != null) {
							online = b;
						}
					}
				}
			} catch (Exception ignored) {
			} finally {
				healthPolling = false;
			}
		}, "academy-copilot-health").start();
	}

	/** A ::copilot command through the game connection, then a fresh look. */
	private static void send(String text) {
		String line = ("::copilot " + text.replaceAll("\\s+", " ")).trim();
		if (line.length() > 256) {
			line = line.substring(0, 256);
		}
		Cheat.sendCheatPacket(JagString.of(line));
		nextPoll = Math.min(nextPoll, System.currentTimeMillis() + 700); // look again shortly
	}

	// ---- the goal area ----

	private static String text() {
		return input.toString();
	}

	private static void setText(String s) {
		input = new StringBuilder(s == null ? "" : s.length() > GOAL_MAX ? s.substring(0, GOAL_MAX) : s);
		cursor = input.length();
		editScroll = 0;
	}

	private static void run() {
		String t = text().trim();
		if (t.isEmpty()) {
			return;
		}
		typing = false;
		if (editingSaved >= 0) {
			Panel d = data;
			if (d != null && d.saved != null && editingSaved < d.saved.size() && !t.equals(d.saved.get(editingSaved).goal)) {
				send("#edit " + editingSaved + " " + t);
			}
			send("#start " + editingSaved); // keeps the saved goal's handoff note
		} else {
			send("#goal " + t);
		}
		editingSaved = -1;
		dirty = false;
		shownGoal = null;
	}

	private static void revert() {
		typing = false;
		editingSaved = -1;
		dirty = false;
		shownGoal = null;
		setText("");
	}

	/** Keys while the editor has the keyboard; called with the frame's key queue, which it empties. */
	public static void keys() {
		if (codeTyping) {
			codeKeys();
			return;
		}
		int n = InterfaceList.keyQueueSize;
		for (int i = 0; i < n; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			boolean ctrl = Keyboard.pressedKeys[Keyboard.KEY_CTRL];
			if (code == 13) { // Escape
				typing = false;
			} else if (code == Keyboard.KEY_ENTER && ctrl) {
				run();
			} else if (code == Keyboard.KEY_ENTER) {
				insert("\n");
			} else if (code == Keyboard.KEY_BACK_SPACE) {
				if (cursor > 0) {
					input.deleteCharAt(--cursor);
					dirty = true;
				}
			} else if (code == 101 || c == 127) { // Delete
				if (cursor < input.length()) {
					input.deleteCharAt(cursor);
					dirty = true;
				}
			} else if (code == Keyboard.KEY_LEFT) {
				cursor = Math.max(0, cursor - 1);
			} else if (code == Keyboard.KEY_RIGHT) {
				cursor = Math.min(input.length(), cursor + 1);
			} else if (code == 102) { // Home
				cursor = 0;
			} else if (code == 103) { // End
				cursor = input.length();
			} else if (ctrl && (c == 'v' || c == 'V' || c == 22)) {
				try {
					Object pasted = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().getData(java.awt.datatransfer.DataFlavor.stringFlavor);
					insert(String.valueOf(pasted).replace('\r', ' '));
				} catch (Exception ignored) {
				}
			} else if (c >= 32 && c < 127 && !ctrl) {
				insert(String.valueOf((char) c));
			}
		}
		InterfaceList.keyQueueSize = 0;
	}

	/** Keys while Connect's code box has the keyboard: letters (the code's), Backspace, Enter looks it up, Esc leaves. */
	private static void codeKeys() {
		int n = InterfaceList.keyQueueSize;
		for (int i = 0; i < n; i++) {
			int k = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (k == 13) { // Escape
				typing = false;
			} else if (k == Keyboard.KEY_ENTER) {
				typing = false;
				if (code.length() > 0) {
					look(code.toString());
				}
			} else if (k == Keyboard.KEY_BACK_SPACE) {
				if (code.length() > 0) {
					code.setLength(code.length() - 1);
				}
			} else if (Character.isLetter(c) && c < 127 && code.length() < 9) {
				code.append(Character.toUpperCase((char) c));
				looked = null;
			} else if (c == '-' && code.length() < 9) {
				code.append('-');
			}
		}
		InterfaceList.keyQueueSize = 0;
	}

	private static void insert(String s) {
		int room = GOAL_MAX - input.length();
		if (room <= 0) {
			return;
		}
		if (s.length() > room) {
			s = s.substring(0, room);
		}
		input.insert(cursor, s);
		cursor += s.length();
		dirty = true;
	}

	// ---- drawing (after the interfaces, over the side panel) ----

	public static void draw() {
		if (!active || panelX < 0 || Fonts.p11Full == null || Fonts.p12Full == null) {
			return;
		}
		poll();
		pollHealth();
		hitBoxes.clear();
		hitActs.clear();
		int[] clip = AcademyFleet.saveClip(); // AcademyFleet's fills and clip: HD (GL) draws none of SoftwareRaster's
		AcademyFleet.clip(panelX, panelY, panelX + W, panelY + H);
		AcademyFleet.fill(panelX, panelY, W, H, 0x3e3529); // the side panel's stone, flat
		button(6, 4, 58, 18, "Goal", !savedView && !aiView, () -> savedView = aiView = false, Fonts.p12Full, true);
		button(67, 4, 58, 18, "Saved", savedView, () -> {
			typing = false;
			savedView = true;
			aiView = false;
		}, Fonts.p12Full, true);
		button(128, 4, 56, 18, "Connect", aiView, () -> {
			typing = false;
			aiView = true;
			savedView = false;
		}, Fonts.p12Full, true);
		if (aiView) {
			drawAi();
		} else if (savedView) {
			drawSaved();
		} else {
			drawNow();
		}
		AcademyFleet.restoreClip(clip);
	}

	private static void drawNow() {
		Font p11 = Fonts.p11Full, p12 = Fonts.p12Full;
		Panel d = data;
		Session s = d == null ? null : d.session;
		boolean live = s != null && !"stopped".equals(s.state);
		String state = s == null || "stopped".equals(s.state) ? "Idle" : Character.toUpperCase(s.state.charAt(0)) + s.state.substring(1);
		int colour = state.equals("Running") ? GREEN : state.equals("Paused") ? YELLOW : state.equals("Requested") ? ORANGE : MUTED;
		text(p12, state, 6, 38, colour);
		String note = AcademyWatch.on() ? "watching: this AI is its player's" : !error.isEmpty() ? error : d != null && !d.dispatcher && live ? (d.linked ? "waiting for your AI to take it" : "no agent dispatcher running") : live ? s.status : s != null && s.summary != null ? "Last: " + s.summary : null;
		if (note != null && !note.isEmpty()) {
			int x = 12 + width(p12, state);
			text(p11, fit(p11, note, 184 - x), x, 37, AcademyWatch.on() ? MUTED : !error.isEmpty() ? ORANGE : live ? CYAN : MUTED);
		}
		String st = s == null || s.state == null ? "stopped" : s.state;
		button(6, 44, 56, 18, "Pause", false, () -> send("pause"), p11, st.equals("running"));
		button(67, 44, 56, 18, "Resume", false, () -> send("resume"), p11, st.equals("paused") || (st.equals("stopped") && s != null && s.note != null));
		button(128, 44, 56, 18, "Stop", false, () -> send("stop"), p11, !st.equals("stopped"));
		Boolean on = online;
		boolean own = d != null && d.own;
		if (on != null || own) { // a dot and a line: can a co-pilot run now (the player's own AI, or the world's)
			boolean up = on != null && on, can = own || up;
			int dot = can ? GREEN : d != null && d.linked ? YELLOW : RED;
			AcademyFleet.fill(panelX + 7, panelY + 68, 4, 6, dot);
			AcademyFleet.fill(panelX + 6, panelY + 69, 6, 4, dot);
			java.util.List<String> lines = new java.util.ArrayList<>(); // two lines: the offline one is wider than the panel
			wrapWithOffsets(p11, status(up, own, d != null && d.linked), 170, lines, new java.util.ArrayList<>());
			for (int i = 0; i < Math.min(2, lines.size()); i++) {
				text(p11, lines.get(i), 16, 76 + i * 11, can ? GREEN : d != null && d.linked ? YELLOW : MUTED);
			}
		}
		// the goal area shows the running goal until it is typed into
		if (editingSaved < 0 && !dirty && !typing) {
			String goal = live ? s.goal : null;
			if (goal == null ? shownGoal != null : !goal.equals(shownGoal)) {
				setText(goal);
				shownGoal = goal;
			}
		}
		boolean changed = live && editingSaved < 0 && !text().trim().equals(s.goal == null ? "" : s.goal.trim());
		String label = editingSaved >= 0 ? "Saved goal " + (editingSaved + 1) : live ? (changed ? "Goal (changed, not sent)" : "Goal (running)") : "Goal";
		text(p11, label, 6, 101, changed ? YELLOW : ORANGE);
		String count = input.length() + "/" + GOAL_MAX;
		text(p11, count, 184 - width(p11, count), 101, MUTED);
		AcademyFleet.fill(panelX + EX, panelY + EY, EW, EH, FIELD);
		AcademyFleet.rect(panelX + EX, panelY + EY, EW, EH, typing ? ORANGE : FIELD_EDGE);
		hit(EX, EY, EW, EH, () -> {
			typing = true;
			codeTyping = false;
		}, true);
		int rows = (EH - 4) / 11;
		java.util.List<String> lines = new java.util.ArrayList<>();
		java.util.List<Integer> starts = new java.util.ArrayList<>(); // each line's offset in the text, for the cursor
		wrapWithOffsets(p11, text(), EW - 8, lines, starts);
		if (lines.isEmpty() && !typing) {
			java.util.List<String> hint = new java.util.ArrayList<>();
			wrapWithOffsets(p11, "Click to type a goal. Ctrl+Enter runs it, Esc leaves the box.", EW - 8, hint, new java.util.ArrayList<>());
			for (int i = 0; i < hint.size(); i++) {
				text(p11, hint.get(i), EX + 4, EY + 13 + i * 11, MUTED);
			}
		}
		int cursorLine = 0;
		for (int i = 0; i < starts.size(); i++) {
			if (starts.get(i) <= cursor) {
				cursorLine = i;
			}
		}
		if (typing) { // keep the cursor's line in view
			editScroll = Math.max(Math.min(editScroll, cursorLine), cursorLine - rows + 1);
		}
		editScroll = Math.max(0, Math.min(editScroll, Math.max(0, lines.size() - rows)));
		for (int i = editScroll; i < Math.min(lines.size(), editScroll + rows); i++) {
			text(p11, lines.get(i), EX + 4, EY + 13 + (i - editScroll) * 11, WHITE);
		}
		if (typing && (System.currentTimeMillis() / 500) % 2 == 0) {
			int line = Math.min(cursorLine, Math.max(0, lines.size() - 1));
			String before = lines.isEmpty() ? "" : lines.get(line).substring(0, Math.max(0, Math.min(lines.get(line).length(), cursor - starts.get(line))));
			int cx = panelX + EX + 4 + width(p11, before), cy = panelY + EY + 3 + (line - editScroll) * 11;
			AcademyFleet.fill(cx, cy, 1, 11, WHITE);
		}
		boolean has = !text().trim().isEmpty();
		String main = live && editingSaved < 0 ? "Update" : "Run";
		button(6, 239, 58, 19, main, false, AcademyCopilot::run, p12, has && (editingSaved >= 0 ? !live : !live || changed));
		button(67, 239, 58, 19, "Save", false, () -> {
			typing = false;
			String t = text().trim();
			send(editingSaved >= 0 ? "#edit " + editingSaved + " " + t : "#save " + t);
		}, p12, has);
		button(128, 239, 56, 19, "Revert", false, AcademyCopilot::revert, p12, dirty || editingSaved >= 0);
	}

	/** Connect: the setup to copy for each AI app or the player's own model, a machine's code to look up (its approval,
	 *  once looked up, in the code's place), and the AIs signed in to the account, a dot for whether each is calling now
	 *  and Disconnect. The note line at the foot answers the last action. */
	private static void drawAi() {
		Font p11 = Fonts.p11Full;
		Panel d = data;
		String agent = GlobalJsonConfig.agentUrl();
		text(p11, "Copy setup for", COL1, 37, ORANGE);
		String[] apps = {"Claude Code", "Claude Desktop", "ChatGPT", "Cursor", "Own model"};
		String[] copied = {claudeCommand(agent), mcpUrl(agent), mcpUrl(agent), cursorJson(agent), ownCommand(agent)};
		String[] notes = {"Copied: paste it in a terminal, then sign in (/mcp).", "Copied: Settings > Connectors > Add custom connector.",
			"Copied: Settings > Connectors > Create.", "Copied: Cursor Settings > MCP > Add new server.", "Copied: run it in a terminal, then check the code it shows."};
		for (int i = 0; i < apps.length; i++) {
			int n = i, x = i == apps.length - 1 && apps.length % 2 == 1 ? (W - COL_W) / 2 : i % 2 == 0 ? COL1 : COL2; // an odd last one centred
			button(x, 41 + (i / 2) * (ROW_H + 2), COL_W, ROW_H, apps[i], false, () -> copy(copied[n], notes[n]), p11, true);
		}
		int y = 41 + ((apps.length + 1) / 2) * (ROW_H + 2) + 14;
		Device v = looked;
		if (v != null) {
			text(p11, "Approve this machine?", COL1, y, YELLOW);
			java.util.List<String> l = wrap(p11, deviceAsk(v), 176);
			int asked = l.size();
			l.addAll(wrap(p11, "Code " + v.code + ": approve only your own.", 176));
			for (int i = 0; i < l.size(); i++) {
				text(p11, l.get(i), COL1, y + 13 + i * 11, i < asked ? WHITE : CYAN);
			}
			y += 4 + 11 * l.size() + 2;
			String c = v.code, machine = v.machine == null ? "the machine" : v.machine;
			button(COL1, y, COL_W, ROW_H, "Approve", false, () -> {
				looked = null;
				code.setLength(0);
				act("/api/devices/approve", java.util.Map.of("code", c), "Approved " + machine + ".");
			}, p11, !acting);
			button(COL2, y, COL_W, ROW_H, "Deny", false, () -> {
				looked = null;
				code.setLength(0);
				act("/api/devices/deny", java.util.Map.of("code", c), "Denied " + machine + ".");
			}, p11, !acting);
		} else {
			text(p11, "Machine code", COL1, y, ORANGE);
			y += 4;
			boolean inBox = typing && codeTyping;
			sprite(FACE_FIELD, COL1, y, COL_W, ROW_H, AcademyCopilot::field);
			if (inBox) {
				AcademyFleet.rect(panelX + COL1, panelY + y, COL_W, ROW_H, ORANGE);
			}
			String shown = code.length() == 0 && !inBox ? "BCDF-GHJK" : code.toString();
			text(p11, shown + (inBox && (System.currentTimeMillis() / 500) % 2 == 0 ? "|" : ""), COL1 + 5, y + 14, code.length() == 0 && !inBox ? MUTED : WHITE);
			hit(COL1, y, COL_W, ROW_H, () -> {
				typing = true;
				codeTyping = true;
			}, true);
			button(COL2, y, COL_W, ROW_H, "Check", false, () -> look(code.toString()), p11, code.length() > 0 && !acting);
		}
		y += ROW_H + 14;
		text(p11, "Connected", COL1, y, ORANGE);
		y += 4;
		java.util.List<String> note = wrap(p11, ownNote, 176);
		note = note.subList(0, Math.min(3, note.size()));
		int noteTop = H - 4 - 11 * note.size();
		java.util.List<Ai> ais = d == null || d.ais == null ? java.util.Collections.emptyList() : d.ais;
		if (d != null && ais.isEmpty()) {
			text(p11, "None", COL1, y + 14, MUTED);
		}
		for (Ai a : ais) {
			if (y + ROW_H > noteTop) {
				break; // the note line keeps its room
			}
			int dot = a.connected ? GREEN : YELLOW; // calling now, or signed in and idle
			AcademyFleet.fill(panelX + 7, panelY + y + 7, 4, 6, dot);
			AcademyFleet.fill(panelX + 6, panelY + y + 8, 6, 4, dot);
			text(p11, fit(p11, aiLine(a), COL2 - 4 - 16), 16, y + 14, WHITE);
			String id = a.id, who = "player".equals(a.kind) || a.name == null ? "your AI" : a.name;
			button(COL2, y, COL_W, ROW_H, "Disconnect", false, () -> act("/api/mcp-token/revoke", java.util.Map.of("id", id), "Disconnected " + who + "."), p11, !acting);
			y += ROW_H + 2;
		}
		for (int i = 0; i < note.size(); i++) {
			text(p11, note.get(i), COL1, noteTop + 9 + i * 11, CYAN);
		}
	}

	/** OSRS's text field (its bank search box's pieces, 1123-1125), [s]'s width. */
	private static void field(SoftwareSprite s) {
		AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(1124), 4, s.width - 4, 0);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(1123), 0, 0);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(1125), s.width - 4, 0);
	}

	/** [text] word-wrapped to [w]. */
	private static java.util.List<String> wrap(Font f, String text, int w) {
		java.util.List<String> out = new java.util.ArrayList<>();
		wrapWithOffsets(f, plain(text), w, out, new java.util.ArrayList<>());
		return out;
	}

	private static void drawSaved() {
		Font p11 = Fonts.p11Full, p12 = Fonts.p12Full;
		Panel d = data;
		java.util.List<Saved> saved = d == null || d.saved == null ? java.util.Collections.emptyList() : d.saved;
		if (saved.isEmpty()) {
			java.util.List<String> l = new java.util.ArrayList<>();
			wrapWithOffsets(p11, !error.isEmpty() ? error : "No saved goals yet. Type a goal under Goal and press Save; a saved goal remembers where the agent left off.", 176, l, new java.util.ArrayList<>());
			for (int i = 0; i < l.size(); i++) {
				text(p11, l.get(i), 6, 40 + i * 12, MUTED);
			}
			return;
		}
		text(p11, "Click one to read, change or start it.", 6, 36, MUTED);
		for (int i = 0; i < Math.min(6, saved.size()); i++) {
			Saved g = saved.get(i);
			int y = 42 + i * 35, n = i;
			box(4, y, 160, 32, BOX);
			java.util.List<String> l = new java.util.ArrayList<>();
			wrapWithOffsets(p11, g.goal == null ? "" : g.goal.replaceAll("\\s+", " "), 150, l, new java.util.ArrayList<>());
			for (int k = 0; k < Math.min(2, l.size()); k++) {
				text(p11, k == 1 && l.size() > 2 ? fit(p11, l.get(k) + " ...", 150) : l.get(k), 8, y + 13 + k * 11, WHITE);
			}
			if (g.note != null) {
				text(p11, "*", 156, y + 12, ORANGE); // a handoff note to continue from
			}
			hit(4, y, 160, 32, () -> {
				setText(g.goal);
				editingSaved = n;
				dirty = false;
				savedView = false;
			}, false);
			box(166, y, 20, 32, BOX);
			Fonts.p12Full.renderCenter(JagString.of("x"), panelX + 176, panelY + y + 20, ORANGE, 0);
			hit(166, y, 20, 32, () -> send("#forget " + n), false);
		}
	}

	// ---- helpers ----

	private static void text(Font f, String s, int x, int y, int colour) {
		f.renderLeft(JagString.of(plain(s)), panelX + x, panelY + y, colour, 0);
	}

	/** The game's fonts have no curly quotes or dashes: the agent's text in plain ones. */
	private static String plain(String s) {
		return s.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201c', '"').replace('\u201d', '"').replace('\u2013', '-').replace('\u2014', '-').replace("\u2026", "...");
	}

	private static int width(Font f, String s) {
		return f.getStringWidth(JagString.of(s));
	}

	/** Word-wraps text (newlines break lines), recording where each line starts in the text. */
	private static void wrapWithOffsets(Font f, String text, int w, java.util.List<String> out, java.util.List<Integer> starts) {
		int base = 0;
		for (String par : text.split("\n", -1)) {
			String line = "";
			int lineStart = base, at = base;
			for (String word : par.split(" ", -1)) {
				String next = line.isEmpty() ? word : line + " " + word;
				if (!line.isEmpty() && width(f, next) > w) {
					out.add(line);
					starts.add(lineStart);
					line = word;
					lineStart = at;
				} else {
					line = next;
				}
				at += word.length() + 1;
			}
			if (!(line.isEmpty() && text.isEmpty())) {
				out.add(line);
				starts.add(lineStart);
			}
			base += par.length() + 1;
		}
	}

	private static String fit(Font f, String s, int w) {
		if (width(f, s) <= w) {
			return s;
		}
		String t = s;
		while (!t.isEmpty() && width(f, t + "...") > w) {
			t = t.substring(0, t.length() - 1);
		}
		return t.trim() + "...";
	}

	private static void box(int x, int y, int w, int h, int fill) {
		x += panelX;
		y += panelY;
		AcademyFleet.fill(x, y, w, h, fill);
		AcademyFleet.fill(x, y, w, 1, LIGHT);
		AcademyFleet.fill(x, y, 1, h, LIGHT);
		AcademyFleet.fill(x, y + h - 1, w, 1, DARK);
		AcademyFleet.fill(x + w - 1, y, 1, h, DARK);
	}

	private static void button(int x, int y, int w, int h, String label, boolean on, Runnable act, Font f, boolean enabled) {
		if (!sprite(face(w, h, on), x, y, w, h, s -> stone(s, on))) {
			box(x, y, w, h, on ? BOX_ON : BOX); // until OSRS's pieces are loaded
		}
		f.renderCenter(JagString.of(label), panelX + x + w / 2, panelY + y + h - 5, enabled ? (on ? WHITE : ORANGE) : DISABLED, 0);
		if (enabled) {
			hit(x, y, w, h, act, false);
		}
	}

	/** OSRS's stone text button (its Grand Exchange's, 1141-1149); [on], its stone in the red of its selected faces. */
	private static void stone(SoftwareSprite s, boolean on) {
		AcademyOsrsUi.smallButton(s);
		for (int i = 0; on && i < s.pixels.length; i++) {
			int p = s.pixels[i], lum = ((p >> 16 & 0xff) + (p >> 8 & 0xff) + (p & 0xff)) / 3;
			if (p != 0) {
				s.pixels[i] = Math.min(255, lum * 8 / 5) << 16 | lum * 3 / 8 << 8 | lum * 3 / 8;
			}
		}
	}

	/** The face sprite for a [w] x [h] button, [on] or not: made once from OSRS's pieces (FACE + 1 on). */
	private static int face(int w, int h, boolean on) {
		return faces.computeIfAbsent(w << 16 | h << 1 | (on ? 1 : 0), k -> faces.size() < FACES ? FACE_FIELD + 1 + faces.size() : -1);
	}

	/** Draws sprite [id] at x, y, made by [paint] at w x h first if it is not in the cache; false if it can't be yet. */
	private static boolean sprite(int id, int x, int y, int w, int h, java.util.function.Consumer<SoftwareSprite> paint) {
		if (id < 0) {
			return false;
		}
		AcademyOsrsUi.face(id, w, h, paint);
		Sprite sp = (Sprite) Component.sprites.get(id);
		if (sp != null) {
			sp.render(panelX + x, panelY + y);
		}
		return sp != null;
	}

	private static void hit(int x, int y, int w, int h, Runnable act, boolean editor) {
		hitBoxes.add(new int[] {x, y, w, h, editor ? 1 : 0});
		hitActs.add(act);
	}

	private AcademyCopilot() {
	}
}
