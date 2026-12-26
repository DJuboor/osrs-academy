package rt4;

import com.google.gson.Gson;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

/**
 * academy: Report a bug. The Bug Report plugin's panel (its button pinned at the bottom of the side bar): the player types
 * what went wrong and presses Submit. "::bug" or "/bug" on the chat line, or the Report a bug key (F12 unless changed in
 * All Settings), opens that panel; "::bug <text>" sends at once. With the plugin off, the key opens a one-line box
 * (AcademyPrompt) instead. The report carries the frame the screen showed when it was asked for (the software frame buffer, or the GL renderer's frame as it read it back after the last swap), and what
 * only this client knows: the interfaces open, the last chat lines, the tail of its own output, its settings, its
 * build and renderer and window. It goes to the world's POST /api/bugreport with this login's session key
 * (AcademySession), which the world checks is this player's own; the world adds its own view and answers in chat with the
 * report's id (the server's platform.live.BugReports). At the login or logout screen there is no session key: the report goes
 * unsigned to /api/bugreport/title with the screen and this client's log, naming nobody (a report
 * from the login screen), its screen at most [TITLE_PNG_MAX].
 *
 * A feature request is the same report with kind "feature": its own button beside Report a
 * bug, its own panel, and the world keeps the kind in report.json, so a triage lists the two apart. A report's text is at
 * most [TEXT_MAX] characters, the world's limit too.
 */
public final class AcademyBugReport {
	public static final String KEY_NAME = "Report a bug";
	static final int CHAT_LINES = 30, LOG_LINES = 400;
	public static final int TEXT_MAX = 4000;
	public static final String BUG = "bug", FEATURE = "feature";
	/** The PNG at most this big (the world takes 3 MB in all, and base64 adds a third): a bigger frame goes at half size. */
	static final int PNG_MAX = 2 << 20;
	/** A login-screen report's PNG at most this big (the world takes 1 MB for one, base64 and all). */
	static final int TITLE_PNG_MAX = 600 << 10;
	private static final Pattern TAGS = Pattern.compile("<[^>]*>");
	private static final Pattern SECRET = Pattern.compile("(?i)pass|token|secret|login");

	private static volatile boolean frameWanted;
	private static String textWaiting; // the text a command gave: sent once the frame is taken
	private static String kindWaiting = BUG; // and its kind
	private static BiConsumer<Boolean, String> doneWaiting; // and who hears how it went (the panel)
	/** The Bug Report plugin's panel, opened on the client's behalf; null while the plugin is off. */
	public static volatile Runnable panel;
	private static int[] frame;
	private static int frameW, frameH;

	static boolean bot(int kind) {
		return kind == AcademyNameIcons.BOT || kind == AcademyNameIcons.RL_AGENT || kind == AcademyNameIcons.RESIDENT;
	}

	static final class Trail {
		final java.util.ArrayDeque<String> steps = new java.util.ArrayDeque<>();
		void add(String tile) {
			if (tile.equals(steps.peekLast())) return;
			if (steps.size() == 32) steps.removeFirst();
			steps.addLast(tile);
		}
	}

	private static final java.util.Map<Player, Trail> trails = new java.util.WeakHashMap<>();

	static void observeBots() {
		for (int i = 0; i < PlayerList.size; i++) {
			Player p = PlayerList.players[PlayerList.ids[i]];
			if (p != null && bot(p.nameKind)) {
				trails.computeIfAbsent(p, key -> new Trail()).add((Camera.originX + (p.xFine >> 7)) + "," +
					(Camera.originY + (p.yFine >> 7)) + "," + Player.plane);
			}
		}
	}

	static void reportBot(int index, String label) {
		if (index < 0 || index >= PlayerList.players.length || PlayerList.self == null || PlayerList.self.username == null) return;
		Player p = PlayerList.players[index];
		if (p == null || !bot(p.nameKind) || p.username == null || !label.contains(p.username.toString())) {
			message("That bot is out of view.");
			return;
		}
		String name = p.username.toString(), player = PlayerList.self.username.toString();
		String path = String.join(" / ", trails.getOrDefault(p, new Trail()).steps);
		// the screen as it was at the click, for the staff who read the report: taken before the box is over it
		botScreen = null;
		botPrompt = () -> AcademyPrompt.open("Report Bug · " + name + " (Enter sends it with your screen, Esc cancels)", "", 1500, answer -> {
			Shot shot = botScreen;
			botScreen = null;
			if (answer.trim().isEmpty()) return;
			Map<String, String> data = new LinkedHashMap<>();
			data.put("player", player);
			data.put("bot", name);
			data.put("text", answer.trim());
			data.put("trail", path);
			String url = GlobalJsonConfig.agentUrl() + "/api/bugreport";
			new Thread(() -> {
				try {
					if (shot != null) data.put("screen", Base64.getEncoder().encodeToString(png(shot.px, shot.w, shot.h)));
				} catch (Exception | OutOfMemoryError ex) { // the report goes without its picture
				}
				try {
					String error = post(url, new Gson().toJson(data).getBytes(StandardCharsets.UTF_8))[0];
					if (error != null) AcademyRuneLite.clientThreadLater(() -> message(error));
				} catch (Exception ex) {
					AcademyRuneLite.clientThreadLater(() -> message("Could not send the bot report."));
				}
			}, "bot-report").start();
		}, null);
	}

	/** A bot report's box, waiting for the frame that goes with it, and that frame. */
	private static Runnable botPrompt;
	private static Shot botScreen;

	/** A frame as it was shown. */
	static final class Shot {
		final int[] px;
		final int w, h;

		Shot(int[] px, int w, int h) {
			this.px = px;
			this.w = w;
			this.h = h;
		}
	}

	private AcademyBugReport() {
	}

	/** "::bug <text>" from the chat line: true when it was this (the line is the client's, never sent to the world). */
	public static boolean command(String line) {
		String l = line.trim();
		if (!l.regionMatches(true, 0, "::bug", 0, 5) || (l.length() > 5 && l.charAt(5) != ' ')) {
			return false;
		}
		report(l.substring(5));
		return true;
	}

	/** A report with this text: the next finished frame is taken, then it is sent. No text opens the panel. */
	public static void report(String text) {
		if (text == null || text.trim().isEmpty()) {
			if (panel != null || AcademyPhone.on && AcademyPhone.report != null) {
				key();
			} else {
				message("Say what went wrong: ::bug <what happened>, or press " + AcademyHotkeys.name(keyCode()) + ".");
			}
			return;
		}
		textWaiting = text.trim();
		kindWaiting = BUG;
		doneWaiting = null;
		frameWanted = true;
	}

	/** The key: the frame as it is now, then the panel (or, with the plugin off, the box) to say what went wrong in. */
	public static void key() {
		if (AcademyPrompt.isOpen()) {
			return;
		}
		Runnable phone = AcademyPhone.report;
		if (AcademyPhone.on && phone != null) { // the phone's own report sheet, which takes its own picture of the screen
			phone.run();
			return;
		}
		textWaiting = null;
		frameWanted = true;
		Runnable open = panel;
		if (open != null) {
			open.run();
		}
	}

	/** The panel was opened: the frame as it is now goes with the report it sends. */
	public static void panelOpened() {
		AcademyRuneLite.clientThreadLater(() -> {
			if (textWaiting == null) {
				frameWanted = true;
			}
		});
	}

	/**
	 * The panel's Submit, from any thread: sent with the frame taken when the panel opened (or the next one); [done] hears
	 * whether the world took it and what to say (on the request's thread or the client's).
	 */
	public static void submit(String kind, String text, BiConsumer<Boolean, String> done) {
		AcademyRuneLite.clientThreadLater(() -> {
			if (text == null || text.trim().isEmpty()) {
				done.accept(false, FEATURE.equals(kind) ? "Say what you would like first." : "Say what went wrong first.");
			} else if (frame == null) {
				textWaiting = text.trim();
				kindWaiting = kind;
				doneWaiting = done;
				frameWanted = true;
			} else {
				send(kind, text.trim(), done);
			}
		});
	}

	/**
	 * A report with the screen it was written on (a phone's bug button, which keeps one written before the
	 * login until there is one): from any thread, sent as Submit sends; [done] hears how it went.
	 */
	public static void submit(String kind, String text, int[] px, int w, int h, BiConsumer<Boolean, String> done) {
		AcademyRuneLite.clientThreadLater(() -> {
			if (client.gameState != 30 || PlayerList.self == null) {
				done.accept(false, LOG_IN);
				return;
			}
			frame = px;
			frameW = w;
			frameH = h;
			send(kind, text.trim(), done);
		});
	}

	/** What a report of a kind is called: "Bug report", "Feature request". */
	static String noun(String kind) {
		return FEATURE.equals(kind) ? "Feature request" : "Bug report";
	}

	private static final String LOG_IN = "Log in first: a report goes with your character and the game's screen.";

	static int keyCode() {
		for (int i = 0; i < AcademyHotkeys.TABS.length; i++) {
			if (KEY_NAME.equals(AcademyHotkeys.TABS[i])) {
				return AcademyHotkeys.keys[i];
			}
		}
		return 0;
	}

	/** Called by the render loop once a frame is complete, before it is shown (as AcademyDriver's test shot). */
	public static void framePresented() {
		if (botPrompt != null) {
			Shot shot = shot();
			if (shot != null) {
				botScreen = shot;
				Runnable open = botPrompt;
				botPrompt = null;
				open.run();
			}
		}
		if (!frameWanted) { // the login screen's frame too: a report from there goes unsigned (send)
			return;
		}
		Shot shot = shot();
		if (shot == null) { // GL before its first frame was read back: the next one
			return;
		}
		frameWanted = false;
		frame = shot.px;
		frameW = shot.w;
		frameH = shot.h;
		if (textWaiting != null) {
			String text = textWaiting, kind = kindWaiting;
			BiConsumer<Boolean, String> done = doneWaiting;
			textWaiting = null;
			kindWaiting = BUG;
			doneWaiting = null;
			send(kind, text, done);
		} else if (panel == null) {
			AcademyPrompt.open("Report a bug: what went wrong? (Enter sends, Esc cancels)", "", TEXT_MAX, t -> send(BUG, t, null), null);
		} // else the panel's Submit sends it
	}

	/** The frame just finished, or null when there is none yet. */
	private static Shot shot() {
		if (GlRenderer.enabled) {
			GlRenderer.readPixels();
			return new Shot(flip(GlRenderer.pixelData, GlRenderer.shotWidth, GlRenderer.shotHeight), GlRenderer.shotWidth, GlRenderer.shotHeight);
		}
		FrameBuffer fb = SoftwareRaster.frameBuffer;
		if (fb == null) {
			return null;
		}
		int w = Math.min(GameShell.canvasWidth, fb.width), h = Math.min(GameShell.canvasHeight, fb.height);
		int[] px = new int[w * h];
		for (int y = 0; y < h; y++) {
			System.arraycopy(fb.pixels, y * fb.width, px, y * w, w);
		}
		return new Shot(px, w, h);
	}

	/** What the client can say: all of it in the game; at the login screen, whose game state is not all there, less. */
	private static Map<String, Object> gatherOrLess() {
		try {
			return gather();
		} catch (RuntimeException e) {
			Map<String, Object> view = new LinkedHashMap<>();
			view.put("gameState", client.gameState);
			view.put("loginScreen", true);
			return view;
		}
	}

	/** GL reads its frame bottom row first: the rows top first, as an image has them. */
	static int[] flip(int[] px, int w, int h) {
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			System.arraycopy(px, (h - 1 - y) * w, out, y * w, w);
		}
		return out;
	}

	/**
	 * On the client thread: what the client knows now, then the frame's encoding and the request on a thread of its own;
	 * [done] (may be null) hears how it went.
	 */
	private static void send(String kind, String text, BiConsumer<Boolean, String> done) {
		String player = client.gameState != 30 || PlayerList.self == null || PlayerList.self.username == null ? null : PlayerList.self.username.toString();
		if (text == null || text.trim().isEmpty() || frame == null) {
			if (done != null) {
				done.accept(false, text == null || text.trim().isEmpty() ? "Say what went wrong first." : "The screen was not taken: try again.");
			}
			return;
		}
		Map<String, Object> view = gatherOrLess();
		java.util.List<String> screens = null;
		if (AcademyTests.onBeta) { // Beta: the test and its step, and the client's last screens (AcademyTests)
			view.put("test", AcademyTests.testView());
			screens = AcademyTests.screens();
		}
		java.util.List<String> ring = screens;
		String log = LOG.tail();
		int[] px = frame;
		int w = frameW, h = frameH;
		frame = null;
		String noun = noun(kind);
		message("Sending your " + noun.toLowerCase() + "...");
		new Thread(() -> {
			String said, id = null;
			try {
				// at the login screen (no player, no session key) the report goes unsigned to the title route
				String url = GlobalJsonConfig.agentUrl() + (player == null ? "/api/bugreport/title" : "/api/bugreport");
				String[] r = post(url, body(kind, player, text, view, log, px, w, h, ring), noun);
				said = r[0]; // null: the world says it in chat, with the report's id
				id = r[1];
			} catch (Exception e) {
				said = noun + " not sent: the world could not be reached (" + e.getClass().getSimpleName() + ")";
			}
			if (said != null) {
				String line = said;
				AcademyRuneLite.clientThreadLater(() -> message(line));
			}
			if (done != null) {
				done.accept(said == null, said != null ? said : "Sent" + (id != null ? " as report " + id : "") + ". Thank you!");
			}
		}, "academy-bugreport").start();
	}

	/** After a 401, the wait for the session key the world sends again on a refusal (the server's Access) before the one retry. */
	static final long KEY_RESENT_MS = 1500;

	/**
	 * POSTs a report with this login's session key: {null, the report's id} when the world took it, else {what to tell
	 * the player, null}. A 401 (a key the world no longer holds, as a client kept through the world's restart, or
	 * none yet) is tried once more with the key the world sends again meanwhile.
	 */
	static String[] post(String url, byte[] body) throws java.io.IOException {
		return post(url, body, noun(BUG));
	}

	static String[] post(String url, byte[] body, String noun) throws java.io.IOException {
		Object[] r = postOnce(url, body);
		if ((int) r[0] == 401) {
			try {
				Thread.sleep(KEY_RESENT_MS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			r = postOnce(url, body);
		}
		int code = (int) r[0];
		Map<?, ?> m = (Map<?, ?>) r[1];
		if (code == 200) {
			return new String[]{null, m == null || m.get("id") == null ? null : String.valueOf(m.get("id"))};
		}
		return new String[]{noun + " not sent: " + (m != null && m.get("error") != null ? m.get("error") : "the world answered " + code), null};
	}

	/**
	 * One POST signed with the key as it is now: {status, its JSON body or null}. Not in fixed-length streaming mode:
	 * there HttpURLConnection drops a 401's body (it can't resend a streamed request for authentication, so it closes
	 * the connection), and the world's reason went unread ("the world answered 401"). A report is at most 3 MB.
	 */
	private static Object[] postOnce(String url, byte[] body) throws java.io.IOException {
		java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
		c.setConnectTimeout(5000);
		c.setReadTimeout(30000);
		c.setRequestMethod("POST");
		c.setDoOutput(true);
		c.setRequestProperty("Content-Type", "application/json");
		AcademySession.sign(c);
		try (OutputStream out = c.getOutputStream()) {
			out.write(body);
		}
		int code = c.getResponseCode();
		java.io.InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
		Map<?, ?> m = null;
		if (in != null) {
			try {
				m = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), Map.class);
			} catch (RuntimeException e) { // not JSON: the status alone says it
			}
		}
		return new Object[]{code, m};
	}

	/** The request's JSON: the kind, the text, the frame as a PNG (base64), the client's output and what it knows. */
	static byte[] body(String kind, String player, String text, Map<String, Object> client, String log, int[] px, int w, int h) throws java.io.IOException {
		return body(kind, player, text, client, log, px, w, h, null);
	}

	/** As above, with Beta's ring of the last screens (base64 PNGs) when there is one. */
	static byte[] body(String kind, String player, String text, Map<String, Object> client, String log, int[] px, int w, int h, List<String> screens) throws java.io.IOException {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("player", player);
		m.put("kind", FEATURE.equals(kind) ? FEATURE : BUG);
		m.put("text", text.length() > TEXT_MAX ? text.substring(0, TEXT_MAX) : text);
		m.put("screen", Base64.getEncoder().encodeToString(png(px, w, h, player == null ? TITLE_PNG_MAX : PNG_MAX)));
		m.put("log", log);
		m.put("client", client);
		if (screens != null && !screens.isEmpty()) {
			m.put("screens", screens);
		}
		return new Gson().toJson(m).getBytes(StandardCharsets.UTF_8);
	}

	/** The frame as a PNG, halved until it is at most [PNG_MAX]. */
	static byte[] png(int[] px, int w, int h) throws java.io.IOException {
		return png(px, w, h, PNG_MAX);
	}

	/** The frame as a PNG, halved until it is at most [max]. */
	static byte[] png(int[] px, int w, int h, int max) throws java.io.IOException {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, w, h, px, 0, w);
		javax.imageio.ImageIO.setUseCache(false); // encoded in memory: no temporary file for a picture this size
		while (true) {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			javax.imageio.ImageIO.write(img, "png", out);
			if (out.size() <= max || img.getWidth() < 64) {
				return out.toByteArray();
			}
			BufferedImage half = new BufferedImage(img.getWidth() / 2, img.getHeight() / 2, BufferedImage.TYPE_INT_RGB);
			java.awt.Graphics2D g = half.createGraphics();
			g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(img, 0, 0, half.getWidth(), half.getHeight(), null);
			g.dispose();
			img = half;
		}
	}

	/** What only the client knows, on the client thread. */
	private static Map<String, Object> gather() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("build", build());
		m.put("renderer", GlRenderer.enabled ? "gl" : "software");
		m.put("window", windowSize());
		m.put("gameState", client.gameState);
		m.put("interfaces", interfaces());
		m.put("chat", chat());
		m.put("settings", settings());
		m.put("plugins", plugins());
		m.put("java", System.getProperty("java.version") + " " + System.getProperty("os.name") + " " + System.getProperty("os.arch"));
		return m;
	}

	private static Map<String, Object> windowSize() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("canvas", GameShell.canvasWidth + "x" + GameShell.canvasHeight);
		if (GameShell.frame != null) {
			m.put("frame", GameShell.frame.getWidth() + "x" + GameShell.frame.getHeight());
		}
		m.put("frameShown", frameW + "x" + frameH);
		return m;
	}

	/** The top-level interface and each interface open in one of its components (id, the component it is in, its type). */
	private static Map<String, Object> interfaces() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("top", InterfaceList.topLevelInterface);
		List<Map<String, Object>> open = new ArrayList<>();
		HashTableIterator it = new HashTableIterator(InterfaceList.openInterfaces);
		for (ComponentPointer p = (ComponentPointer) it.first(); p != null; p = (ComponentPointer) it.next()) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("id", p.interfaceId);
			row.put("in", (int) (p.key >>> 16) + ":" + (int) (p.key & 0xffff));
			row.put("type", p.type);
			open.add(row);
		}
		m.put("open", open);
		m.put("academySettings", AcademySettings.open);
		m.put("prompt", AcademyPrompt.isOpen());
		return m;
	}

	/** Private messages, in and out (3, 6 and 7 typed, 18 and 19 quick chat): never in a report. */
	static final java.util.Set<Integer> PRIVATE = new java.util.HashSet<>(java.util.Arrays.asList(3, 6, 7, 18, 19));
	/** Clan chat (9 typed, 20 quick chat): only the reporter's own lines go in a report. */
	static final java.util.Set<Integer> CLAN = new java.util.HashSet<>(java.util.Arrays.asList(9, 20));

	/** The chat box's last lines, oldest first, as "type name: text" without colour tags. */
	static List<String> chat() {
		return chat(PlayerList.self == null || PlayerList.self.username == null ? "" : PlayerList.self.username.toString());
	}

	/** [chat] for the player named [self]: no private message, and no clan line but [self]'s own. */
	static List<String> chat(String self) {
		List<String> out = new ArrayList<>();
		String me = self.replace('_', ' ').trim();
		for (int i = Math.min(Chat.size, CHAT_LINES) - 1; i >= 0; i--) {
			JagString text = Chat.messages[i];
			if (text == null || PRIVATE.contains(Chat.types[i])) {
				continue;
			}
			String who = Chat.names[i] == null ? "" : TAGS.matcher(Chat.names[i].toString()).replaceAll("");
			if (CLAN.contains(Chat.types[i]) && !who.replace('_', ' ').trim().equalsIgnoreCase(me)) {
				continue;
			}
			out.add(Chat.types[i] + " " + (who.isEmpty() ? "" : who + ": ") + TAGS.matcher(text.toString()).replaceAll(""));
		}
		return out;
	}

	/** The client's two settings files, as they are on disk; a line naming a password or login is left out. */
	private static Map<String, Object> settings() {
		Map<String, Object> m = new LinkedHashMap<>();
		for (String f : new String[]{"academy-settings.json", "runelite-settings.properties"}) {
			m.put(f, redact(read(new File(f))));
		}
		return m;
	}

	static String redact(String text) {
		if (text == null) {
			return null;
		}
		StringBuilder out = new StringBuilder();
		for (String line : text.split("\n", -1)) {
			out.append(SECRET.matcher(line).find() ? "(left out)" : line).append('\n');
		}
		return out.toString();
	}

	private static String read(File f) {
		try {
			return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
		} catch (Exception e) {
			return null;
		}
	}

	/** The RuneLite plugins that are on. */
	private static List<String> plugins() {
		List<String> on = new ArrayList<>();
		if (!net.runelite.client.RuneLite.isRunning()) {
			return on;
		}
		net.runelite.client.plugins.PluginManager pm = net.runelite.client.RuneLite.getInstance(net.runelite.client.plugins.PluginManager.class);
		for (net.runelite.client.plugins.Plugin p : pm.getPlugins()) {
			if (pm.isPluginEnabled(p)) {
				on.add(p.getName());
			}
		}
		return on;
	}

	/** The commit the jar was built from (academy-build.txt, written by the build), and the jar's own size and time. */
	private static Map<String, Object> build() {
		Map<String, Object> m = new LinkedHashMap<>();
		try (java.io.InputStream in = AcademyBugReport.class.getResourceAsStream("/academy-build.txt")) {
			m.put("commit", in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8).trim());
		} catch (Exception e) {
			m.put("commit", null);
		}
		try {
			File jar = new File(AcademyBugReport.class.getProtectionDomain().getCodeSource().getLocation().toURI());
			m.put("jar", jar.getName() + " " + jar.length() + " bytes, " + java.time.Instant.ofEpochMilli(jar.lastModified()));
		} catch (Exception e) {
			m.put("jar", null);
		}
		return m;
	}

	private static void message(String text) {
		Chat.add(JagString.EMPTY, 0, JagString.of(text));
	}

	// ---- the client's own output ----

	static final Tail LOG = new Tail(LOG_LINES);

	/** At start: System.out and System.err go on as before, and their last lines are kept for a report. */
	public static void captureLog() {
		System.setOut(new PrintStream(LOG.tee(System.out), true));
		System.setErr(new PrintStream(LOG.tee(System.err), true));
	}

	/** The last [keep] lines written to the streams it tees. */
	static final class Tail {
		private final int keep;
		private final ArrayDeque<String> lines = new ArrayDeque<>();
		private final ByteArrayOutputStream partial = new ByteArrayOutputStream();

		Tail(int keep) {
			this.keep = keep;
		}

		synchronized void write(int b) {
			if (b == '\n') {
				lines.addLast(new String(partial.toByteArray(), StandardCharsets.UTF_8));
				partial.reset();
				while (lines.size() > keep) {
					lines.removeFirst();
				}
			} else if (b != '\r' && partial.size() < 4096) {
				partial.write(b);
			}
		}

		synchronized String tail() {
			StringBuilder out = new StringBuilder();
			for (String l : lines) {
				out.append(l).append('\n');
			}
			return out.append(new String(partial.toByteArray(), StandardCharsets.UTF_8)).toString();
		}

		OutputStream tee(OutputStream to) {
			return new OutputStream() {
				@Override
				public void write(int b) throws java.io.IOException {
					to.write(b);
					Tail.this.write(b);
				}

				@Override
				public void write(byte[] b, int off, int len) throws java.io.IOException {
					to.write(b, off, len);
					for (int i = off; i < off + len; i++) {
						Tail.this.write(b[i]);
					}
				}

				@Override
				public void flush() throws java.io.IOException {
					to.flush();
				}
			};
		}
	}
}
