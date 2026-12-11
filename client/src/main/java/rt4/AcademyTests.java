package rt4;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * academy: Beta's manual tests (the server's platform.beta), drawn over the game as All Settings is
 * (AcademySettings), in the game's own look: OSRS's window frame, its button faces (812, 813), the cache's tick (1210) and
 * cross (1126), its scrollbar. Built from the approved mockups (/private/tmp/claude-501/beta-tests-design: a, b, c, d).
 *
 * - The **Tests** window: three tabs, one per kind, each with its count. Check is grouped by the issue's area, red to
 *   check and grey when it failed and waits on a fix; each row's line ends before the Steps column. Verify a fix reads
 *   the same. Help reproduce lists the reports on the left and the chosen one on the right: what they saw, steps from
 *   their recorded actions, what Set up gives, and Set up / Reproduced / Couldn't reproduce.
 * - A **test**: what to check, its numbered steps, where, the stats it sets and Worn and Carried as the game's tabs
 *   show them; Set up keeps the Beta character and stages the setup (the world puts it back after).
 * - The **test box** in the game view's top left while a test is set up: the steps, each with its own tick, nit and
 *   cross. A nit or a cross opens the Test notes side panel at that step (or switches its chip if it is open:
 *   AcademyTestSteps); Submit (here or in the panel) sends every step's result and note, the screenshot taken at the press
 *   and the client's last screens and log. End test puts the character back with no result.
 *
 * - The **Tests orb** left of the XP button, under the XP counter, in that button's face with the cache's
 *   tick on it: it opens and shuts the window. Until it is first clicked on this computer, Tutorial Island's yellow
 *   arrow flashes beside it, pointing at it.
 *
 * The window opens when a Beta login first hears from the world, with the orb, and with ::tests. Off Beta (the world answers 404 to
 * /api/beta/tests) nothing shows and nothing is recorded. On Beta the client keeps its last [RING] screens, one every
 * [RING_MS], for a report or a result; they are sent only with one.
 */
public final class AcademyTests {
	static final int LIST_W = 520, LIST_H = 450, REPRO_W = 720, REPRO_H = 470, TEST_W = 700, TEST_H = 476;
	static final int RING = 10, RING_MS = 3000, POLL_MS = 10_000, IDLE_POLL_MS = 60_000;
	static final int ORANGE = 0xff981f, WHITE = 0xffffff, YELLOW = 0xffff00, RED = 0xff0000, GREEN = 0x0dc10d, GREY = 0x9f9f9f,
		TAN = 0xc8b9a0, FAILED_SUB = 0xb08080, NIT = 0xffd24a, PANEL = 0x2b2620, CELL = 0x3e3529, SEL = 0x5a4f3e,
		RULE_OUTER = 0x2e2b23, RULE_INNER = 0x726451, BOX = 0x463d32;
	private static final int CLOSE = 535, CLOSE_OVER = 536, FACE = 812, FACE_ON = 813, TICK = 1210, CROSS = 1126,
		UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792, SLOT = 170;
	static final String[] KINDS = {"Check", "Verify a fix", "Help reproduce"};
	private static final String[] KEYS = {"check", "verify", "reproduce"};
	/** OSRS's skill icons (sprites/sprites.json), by skill. */
	private static final Map<String, Integer> SKILL_ICONS = new LinkedHashMap<>();

	static {
		String[] names = {"attack", "strength", "defence", "ranged", "prayer", "magic", "hitpoints", "agility", "herblore", "thieving", "crafting",
			"fletching", "mining", "smithing", "fishing", "cooking", "firemaking", "woodcutting", "runecraft", "slayer", "farming"};
		for (int i = 0; i < names.length; i++) {
			SKILL_ICONS.put(names[i], 197 + i);
		}
		SKILL_ICONS.put("hunter", 220);
		SKILL_ICONS.put("construction", 221);
	}

	// ---- the world's data (GET /api/beta/tests) ----

	static final class Obj { int id, count, slot = -1; }
	static final class Test {
		int number;
		String title, kind, check, covers, area, where, on, report, filedOn, createdAt;
		List<String> steps;
		boolean settable, failed;
		List<Obj> worn, carried;
		Map<String, Number> stats;
	}
	static final class Data { String build; Integer world; List<Test> check, verify, reproduce; Test current; int passed; }

	static volatile Data data;
	/** The world answered /api/beta/tests: this is Beta. */
	public static volatile boolean onBeta;
	private static volatile boolean polling, asked;
	private static volatile long nextPoll;
	private static volatile String sessionKey, openedFor;
	private static volatile String status = "";

	// ---- what shows ----

	public static boolean open;
	static int tab;
	static Test detail; // a Check or Verify's own page
	static int chosenReport; // Help reproduce's chosen row
	private static int scroll;
	/** The test set up: its box and its results. */
	public static volatile AcademyTestSteps active;
	/** The Test notes side panel: opens at a step (on the EDT), and hears when the results change; set by the plugin. */
	public static volatile IntConsumer notesOpen;
	public static volatile Runnable notesChanged;
	/** The Test notes panel is the one open in the sidebar. */
	public static volatile boolean notesShown;
	/** Hears whether this is Beta when that changes: the Test notes button shows on Beta only; set by the plugin. */
	public static volatile java.util.function.Consumer<Boolean> betaChanged;

	private static void beta(boolean on) {
		boolean was = onBeta;
		onBeta = on;
		java.util.function.Consumer<Boolean> c = betaChanged;
		if (was != on && c != null) {
			c.accept(on);
		}
	}

	private static int x0 = -1, y0, w = LIST_W, h = LIST_H, bx = -1, by, bw, bh;
	private static long handledClick = -1;
	private static final List<int[]> boxes = new ArrayList<>();
	private static final List<Runnable> acts = new ArrayList<>();

	private AcademyTests() {
	}

	// ---- polling and requests ----

	private static String player() {
		return PlayerList.self == null || PlayerList.self.username == null ? null : PlayerList.self.username.toString();
	}

	/** Each frame: ask the world while logged in (every [POLL_MS] while the window or a test shows, else every [IDLE_POLL_MS]). */
	public static void update() {
		String key = AcademySession.key();
		if (!java.util.Objects.equals(key, sessionKey)) { // a new login: ask at once whether this is Beta
			sessionKey = key;
			nextPoll = 0;
			asked = false;
			beta(false);
			active = null;
			data = null;
		}
		long now = System.currentTimeMillis();
		if (client.gameState != 30 || player() == null || polling || now < nextPoll || (asked && !onBeta)) {
			return;
		}
		polling = true;
		String url = GlobalJsonConfig.agentUrl() + "/api/beta/tests?player=" + java.net.URLEncoder.encode(player().replace('_', ' '), StandardCharsets.UTF_8);
		new Thread(() -> {
			try {
				java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
				c.setConnectTimeout(3000);
				c.setReadTimeout(5000);
				AcademySession.sign(c);
				int code = c.getResponseCode();
				if (code == 404) {
					beta(false);
					asked = true;
				} else if (code == 200) {
					try (java.io.Reader r = new java.io.InputStreamReader(AcademyHttp.capped(c.getInputStream()), StandardCharsets.UTF_8)) {
						loaded(new Gson().fromJson(r, Data.class));
					}
				}
			} catch (Exception e) {
				status = "The tests could not be read (" + e.getClass().getSimpleName() + ").";
			} finally {
				nextPoll = System.currentTimeMillis() + (open || active != null ? POLL_MS : IDLE_POLL_MS);
				polling = false;
			}
		}, "academy-tests").start();
	}

	/** The world's answer: kept; the first on a login opens the window; a test set up there (a relog) shows its box. */
	static void loaded(Data d) {
		AcademyRuneLite.clientThreadLater(() -> {
			data = d;
			beta(true);
			asked = true;
			if (d.current != null && (active == null || active.issue != d.current.number)) {
				active = new AcademyTestSteps(d.current.number, d.current.title, d.current.steps);
			} else if (d.current == null && active != null && !sending) {
				active = null;
			}
			if (!java.util.Objects.equals(openedFor, sessionKey)) {
				openedFor = sessionKey;
				open = true;
				int n = list(0).size();
				message(n + " test" + (n == 1 ? "" : "s") + " to check, " + failedCount() + " failed and waiting on a fix.");
			}
			changed();
		});
	}

	private static volatile boolean sending;

	/** POSTs [body] to [path] with the session key, then [done] on the client thread with null (ok) or what went wrong. */
	private static void post(String path, Map<String, Object> body, java.util.function.Consumer<String> done) {
		String player = player();
		if (player == null) {
			return;
		}
		body.put("player", player);
		sending = true;
		new Thread(() -> {
			String err;
			try {
				byte[] bytes = new Gson().toJson(body).getBytes(StandardCharsets.UTF_8);
				java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(GlobalJsonConfig.agentUrl() + path).openConnection();
				c.setConnectTimeout(5000);
				c.setReadTimeout(30000);
				c.setRequestMethod("POST");
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json");
				AcademySession.sign(c);
				try (java.io.OutputStream out = c.getOutputStream()) {
					out.write(bytes);
				}
				int code = c.getResponseCode();
				java.io.InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
				Map<?, ?> m = in == null ? null : new Gson().fromJson(AcademyHttp.text(in), Map.class);
				err = code == 200 ? null : m != null && m.get("error") != null ? String.valueOf(m.get("error")) : "the world answered " + code;
			} catch (Exception e) {
				err = "the world could not be reached (" + e.getClass().getSimpleName() + ")";
			}
			String said = err;
			AcademyRuneLite.clientThreadLater(() -> {
				sending = false;
				done.accept(said);
				nextPoll = 0; // look again now
			});
		}, "academy-tests-post").start();
	}

	static void setUp(Test t) {
		Map<String, Object> b = new LinkedHashMap<>();
		b.put("issue", t.number);
		status = "Setting up...";
		post("/api/beta/setup", b, err -> {
			if (err != null) {
				status = "Not set up: " + err;
				return;
			}
			status = "";
			active = new AcademyTestSteps(t.number, t.title, t.steps);
			open = false;
			detail = null;
			message("Click a step's tick, nit or cross as you go; Submit sends them.");
			changed();
			IntConsumer notes = notesOpen; // the Test notes panel opens at the first step
			if (notes != null) {
				notes.accept(0);
			}
		});
	}

	static void endTest() {
		post("/api/beta/end", new LinkedHashMap<>(), err -> {
			if (err == null) {
				active = null;
				message("Test ended: your Beta character is as it was.");
				changed();
			}
		});
	}

	/** Submit: the screenshot at this press, then every step's result and note, the last screens and the client's log. */
	public static void submit() {
		AcademyTestSteps s = active;
		if (s == null || !s.complete() || sending) {
			return;
		}
		withShot(shot -> {
			Map<String, Object> b = new LinkedHashMap<>();
			b.put("issue", s.issue);
			b.put("steps", s.body());
			attach(b, shot);
			status = "Sending...";
			changed();
			post("/api/beta/result", b, err -> {
				if (err != null) {
					status = "Not sent: " + err;
					message("Your result was not sent: " + err);
				} else {
					String o = s.outcome();
					message(("fail".equals(o) ? "Failed" : "nit".equals(o) ? "Passed with nits" : "Passed") + ": #" + s.issue + ". Thank you. Your Beta character is as it was.");
					active = null;
					status = "";
				}
				changed();
			});
		});
	}

	static void reproduce(Test t, boolean reproduced) {
		withShot(shot -> {
			Map<String, Object> b = new LinkedHashMap<>();
			b.put("issue", t.number);
			b.put("reproduced", reproduced);
			attach(b, shot);
			post("/api/beta/reproduce", b, err -> {
				status = err == null ? (reproduced ? "Sent: #" + t.number + " reproduced." : "Sent: you could not reproduce #" + t.number + ".") : "Not sent: " + err;
				if (err == null && active != null && active.issue == t.number) {
					active = null;
				}
				changed();
			});
		});
	}

	private static void attach(Map<String, Object> b, byte[] shot) {
		if (shot != null) {
			b.put("screen", Base64.getEncoder().encodeToString(shot));
		}
		b.put("screens", screens());
		b.put("log", AcademyBugReport.LOG.tail());
	}

	static void changed() {
		Runnable r = notesChanged;
		if (r != null) {
			javax.swing.SwingUtilities.invokeLater(r);
		}
	}

	/** Marks a step from the box or the panel; a nit or a cross brings the panel to that step. */
	public static void mark(int step, int result) {
		AcademyTestSteps s = active;
		if (s == null) {
			return;
		}
		AcademyTestSteps.Panel p = s.mark(step, result, notesShown);
		IntConsumer opener = notesOpen;
		if (p == AcademyTestSteps.Panel.OPEN && opener != null) {
			opener.accept(step);
		}
		changed();
	}

	// ---- the screen: a ring of the last frames, and the frame at a button's press ----

	private static final ArrayDeque<int[]> ring = new ArrayDeque<>();
	private static final ArrayDeque<int[]> ringSizes = new ArrayDeque<>();
	private static long nextRing;
	private static java.util.function.Consumer<byte[]> shotWanted;

	private static void withShot(java.util.function.Consumer<byte[]> then) {
		shotWanted = then;
	}

	/** After a frame is complete (client's render loop): the ring every [RING_MS] on Beta, and a wanted shot. */
	public static void framePresented() {
		if (!onBeta || client.gameState != 30) {
			return;
		}
		long now = System.currentTimeMillis();
		java.util.function.Consumer<byte[]> want = shotWanted;
		if (now < nextRing && want == null) {
			return;
		}
		int[] px;
		int fw, fh;
		if (GlRenderer.enabled && GlRenderer.pixelData != null && GlRenderer.pixelData.length >= GlRenderer.canvasWidth * GlRenderer.canvasHeight) {
			fw = GlRenderer.canvasWidth;
			fh = GlRenderer.canvasHeight;
			px = AcademyBugReport.flip(GlRenderer.pixelData, fw, fh);
		} else {
			FrameBuffer fb = SoftwareRaster.frameBuffer;
			if (fb == null) {
				return;
			}
			fw = Math.min(GameShell.canvasWidth, fb.width);
			fh = Math.min(GameShell.canvasHeight, fb.height);
			px = new int[fw * fh];
			for (int y = 0; y < fh; y++) {
				System.arraycopy(fb.pixels, y * fb.width, px, y * fw, fw);
			}
		}
		if (now >= nextRing) {
			nextRing = now + RING_MS;
			int hw = fw / 2, hh = fh / 2; // kept at half size
			int[] half = new int[hw * hh];
			for (int y = 0; y < hh; y++) {
				for (int x = 0; x < hw; x++) {
					half[y * hw + x] = px[(y * 2) * fw + x * 2];
				}
			}
			synchronized (ring) {
				ring.addLast(half);
				ringSizes.addLast(new int[] {hw, hh});
				while (ring.size() > RING) {
					ring.removeFirst();
					ringSizes.removeFirst();
				}
			}
		}
		if (want != null) {
			shotWanted = null;
			int[] f = px;
			int ww = fw, hh = fh;
			new Thread(() -> {
				byte[] png = null;
				try {
					png = AcademyBugReport.png(f, ww, hh);
				} catch (Exception ignored) {
				}
				byte[] p = png;
				AcademyRuneLite.clientThreadLater(() -> want.accept(p));
			}, "academy-tests-shot").start();
		}
	}

	/** The ring as base64 PNGs, oldest first (for a result or a bug report on Beta). */
	public static List<String> screens() {
		List<int[]> frames, sizes;
		synchronized (ring) {
			frames = new ArrayList<>(ring);
			sizes = new ArrayList<>(ringSizes);
		}
		List<String> out = new ArrayList<>();
		for (int i = 0; i < frames.size(); i++) {
			try {
				out.add(Base64.getEncoder().encodeToString(AcademyBugReport.png(frames.get(i), sizes.get(i)[0], sizes.get(i)[1])));
			} catch (Exception ignored) {
			}
		}
		return out;
	}

	/** A bug report's view of the test: its issue and the step the box is on (null without one). */
	public static Map<String, Object> testView() {
		AcademyTestSteps s = active;
		if (s == null) {
			return null;
		}
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("issue", s.issue);
		m.put("step", s.chosen() + 1);
		return m;
	}

	/** "::tests" on the chat line opens the window (true: it was this). */
	public static boolean command(String line) {
		if (!line.trim().equalsIgnoreCase("::tests")) {
			return false;
		}
		if (onBeta) {
			open = true;
		} else {
			message("Tests are on the Beta world.");
		}
		return true;
	}

	private static void message(String text) {
		Chat.add(JagString.EMPTY, 0, JagString.of(text));
	}

	// ---- the lists ----

	static List<Test> list(int kind) {
		Data d = data;
		if (d == null) {
			return new ArrayList<>();
		}
		List<Test> l = kind == 0 ? d.check : kind == 1 ? d.verify : d.reproduce;
		return l == null ? new ArrayList<>() : l;
	}

	static int failedCount() {
		int n = 0;
		for (Test t : list(0)) {
			if (t.failed) {
				n++;
			}
		}
		return n;
	}

	/** A kind's rows in the window's order: grouped by area, to check first, then those failed waiting on a fix. */
	static List<Object> rows(int kind) {
		List<Object> out = new ArrayList<>();
		Map<String, List<Test>> groups = new LinkedHashMap<>();
		List<Test> failed = new ArrayList<>();
		for (Test t : list(kind)) {
			if (t.failed) {
				failed.add(t);
			} else {
				groups.computeIfAbsent(t.area == null ? "Other" : t.area, k -> new ArrayList<>()).add(t);
			}
		}
		for (Map.Entry<String, List<Test>> g : groups.entrySet()) {
			out.add(g.getKey());
			out.addAll(g.getValue());
		}
		if (!failed.isEmpty()) {
			out.add("Failed, back when a fix ships");
			out.addAll(failed);
		}
		return out;
	}

	// ---- input ----

	public static boolean over() {
		return at(Mouse.lastMouseX, Mouse.lastMouseY);
	}

	/** Whether x, y is on the window, the test box or the Tests orb. */
	static boolean at(int x, int y) {
		return windowAt(x, y) || (active != null && bx >= 0 && in(x, y, bx, by, bw, bh))
			|| (ox >= 0 && in(x, y, ox, oy, ORB, ORB));
	}

	private static boolean overWindow() {
		return windowAt(Mouse.lastMouseX, Mouse.lastMouseY);
	}

	private static boolean windowAt(int x, int y) {
		return open && x0 >= 0 && in(x, y, x0, y0, w, h);
	}

	private static final AcademyPhone.Hold hold = new AcademyPhone.Hold(); // the phone's finger on the window: it scrolls the list

	public static void menu() {
		if (!over() || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		while (MiniMenu.size > 1) {
			AcademyMenu.remove(MiniMenu.size - 1);
		}
	}

	public static void click() {
		if (overWindow() && MouseWheel.wheelRotation != 0) {
			scroll = Math.max(0, scroll + MouseWheel.wheelRotation * 28);
			AcademyZoom.consumed = true;
		}
		if (hold.held()) { // the phone's finger on the window: it scrolls the list, or is the click where it landed when let go
			if (Mouse.pressedButton != 0) {
				int dy = hold.dragged();
				if (dy != 0) {
					scroll = Math.max(0, hold.from() - dy);
				}
				return;
			}
			int[] at = hold.release();
			if (at != null) {
				act(at[0], at[1]);
			}
			return;
		}
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || !at(Mouse.clickX, Mouse.clickY)) {
			return; // where the click landed: a phone's quick tap has let go, and its pointer left the screen, by now
		}
		handledClick = Mouse.clickTime;
		if (windowAt(Mouse.clickX, Mouse.clickY) && hold.press(scroll)) {
			return;
		}
		act(Mouse.clickX, Mouse.clickY);
	}

	/** The click at x, y: the topmost box's. */
	private static void act(int x, int y) {
		for (int i = boxes.size() - 1; i >= 0; i--) {
			int[] b = boxes.get(i);
			if (x >= b[0] && y >= b[1] && x < b[0] + b[2] && y < b[1] + b[3]) {
				acts.get(i).run();
				return;
			}
		}
	}

	private static boolean in(int mx, int my, int x, int y, int ww, int hh) {
		return mx >= x && my >= y && mx < x + ww && my < y + hh;
	}

	/** A clickable area, in screen coordinates. */
	private static void hit(int x, int y, int ww, int hh, Runnable act) {
		boxes.add(new int[] {x, y, ww, hh});
		acts.add(act);
	}

	// ---- drawing ----

	/** After the interfaces: the test box, then the window over it. */
	public static void draw() {
		boxes.clear();
		acts.clear();
		if (Fonts.p11Full == null || Fonts.b12Full == null || !onBeta || client.gameState != 30) {
			bx = x0 = ox = -1;
			return;
		}
		drawOrb(Mouse.lastMouseX, Mouse.lastMouseY);
		if (active != null) {
			drawBox(active);
		} else {
			bx = -1;
		}
		if (!open) {
			x0 = -1;
			return;
		}
		if (detail != null) {
			w = TEST_W;
			h = TEST_H;
		} else if (tab == 2) {
			w = REPRO_W;
			h = REPRO_H;
		} else {
			w = LIST_W;
			h = LIST_H;
		}
		x0 = Math.max(0, (GameShell.canvasWidth - w) / 2);
		y0 = Math.max(0, (GameShell.canvasHeight - h) / 2 - (detail != null ? 54 : 59)); // as the mockups place them
		if (!sprite(Faces.window(w, h), x0, y0)) {
			return; // OSRS's pieces aren't in sprites/osrs
		}
		hit(x0, y0, w, h, () -> { }); // the window's own clicks stop here
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		Fonts.b12Full.renderCenter(JagString.of(plain(detail != null ? detail.title : "Tests")), x0 + w / 2, y0 + 21, ORANGE, 0);
		osrs(in(mx, my, x0 + w - 33, y0 + 6, 26, 23) ? CLOSE_OVER : CLOSE, x0 + w - 33, y0 + 6);
		hit(x0 + w - 33, y0 + 6, 26, 23, () -> {
			open = false;
			detail = null;
		});
		if (detail != null) {
			drawTest(detail, mx, my);
		} else {
			drawTabs(mx, my);
			if (tab == 2) {
				drawReproduce(mx, my);
			} else {
				drawList(mx, my);
			}
		}
	}

	// ---- the Tests orb, and the arrow at it until it is first used ----

	static final int ORB = 27, ORB_FACE = 1196, ORB_LIT = 1197, ORB_OVER = 1198, ORB_LIT_OVER = 1199, ARROW = 1;
	private static int ox = -1, oy;
	private static final String CONFIG_GROUP = "academy", ORB_USED = "betaTestsOrbUsed";
	private static Boolean orbUsed;

	/** Whether the orb was ever clicked on this computer (RuneLite's settings); the arrow points at it until it is. */
	private static boolean orbUsed() {
		if (orbUsed == null) {
			net.runelite.client.config.ConfigManager c = net.runelite.client.RuneLite.configManager();
			// the group's old name is "lab": a computer that clicked it under that name has it there
			orbUsed = c != null && (Boolean.parseBoolean(c.getConfiguration(CONFIG_GROUP, ORB_USED)) || Boolean.parseBoolean(c.getConfiguration("lab", ORB_USED)));
		}
		return orbUsed;
	}

	private static void useOrb() {
		open = !open;
		detail = null;
		if (!orbUsed()) {
			orbUsed = true;
			net.runelite.client.config.ConfigManager c = net.runelite.client.RuneLite.configManager();
			if (c != null) {
				c.setConfiguration(CONFIG_GROUP, ORB_USED, "true");
			}
		}
	}

	/** Left of the XP button, as OSRS's minimap buttons stand, under the XP counter. */
	private static void drawOrb(int mx, int my) {
		int[] xp = AcademyXpOrb.screen();
		if (xp == null) {
			ox = -1;
			return;
		}
		ox = xp[0] - ORB - 4;
		oy = Math.max(xp[1], AcademyPhone.XP_COUNTER_H + 3); // under the XP counter, which reaches left of the button at the top
		boolean over = in(mx, my, ox, oy, ORB, ORB);
		sprite(Faces.orb(open ? over ? ORB_LIT_OVER : ORB_LIT : over ? ORB_OVER : ORB_FACE), ox, oy);
		hit(ox, oy, ORB, ORB, AcademyTests::useOrb);
		if (over) {
			int n = list(0).size() + list(1).size() + list(2).size();
			String tip = "Tests (" + n + ")";
			Fonts.p11Full.renderRight(JagString.of(tip), ox - 4, oy + ORB / 2 + 4, WHITE, 0);
		} else if (!orbUsed() && System.currentTimeMillis() / 500 % 2 == 0) {
			Sprite a = Faces.arrowRight();
			if (a != null) {
				a.render(ox - a.width - 2, oy + (ORB - a.height) / 2);
			}
		}
	}

	private static void drawTabs(int mx, int my) {
		int tw = (w - 22 - 6) / 3;
		for (int i = 0; i < 3; i++) {
			int tx = x0 + 11 + i * (tw + 3), ty = y0 + 36, k = i;
			boolean on = i == tab;
			sprite(Faces.button(on ? FACE_ON : FACE, tw, 22), tx, ty);
			Fonts.p11Full.renderCenter(JagString.of(KINDS[i] + " (" + list(i).size() + ")"), tx + tw / 2, ty + 15, on ? WHITE : in(mx, my, tx, ty, tw, 22) ? WHITE : ORANGE, 0);
			hit(tx, ty, tw, 22, () -> {
				tab = k;
				scroll = 0;
				chosenReport = 0;
			});
		}
	}

	private static void drawList(int mx, int my) {
		Data d = data;
		List<Test> all = list(tab);
		int open = 0;
		for (Test t : all) {
			if (!t.failed) {
				open++;
			}
		}
		text(Fonts.b12Full, open + (tab == 0 ? " to check" : " to verify"), x0 + 12, y0 + 76, ORANGE);
		Fonts.p11Full.renderRight(JagString.of("Live's build, " + (d == null ? "?" : d.build)), x0 + w - 12, y0 + 76, GREY, 0);
		int lx = x0 + 7, ly = y0 + 84, lw = w - 14, lh = h - 84 - 46;
		inset(lx, ly, lw, lh, PANEL);
		int stepsR = lx + lw - 74, issueR = lx + lw - 24;
		text(Fonts.p11Full, "Test", lx + 6, ly + 14, ORANGE);
		Fonts.p11Full.renderRight(JagString.of("Steps"), stepsR, ly + 14, ORANGE, 0);
		Fonts.p11Full.renderRight(JagString.of("Issue"), issueR, ly + 14, ORANGE, 0);
		SoftwareRaster.fillRect(lx + 2, ly + 18, lw - 20, 1, RULE_INNER);
		int subW = stepsR - width(Fonts.p11Full, "Steps") - 10 - (lx + 10);
		// the rows' heights, to scroll
		List<Object> rows = rows(tab);
		int content = 0;
		for (Object r : rows) {
			content += r instanceof String ? 22 : 28;
		}
		int viewTop = ly + 20, viewH = lh - 22;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, content - viewH)));
		int[] clip = new int[4];
		SoftwareRaster.saveClip(clip);
		SoftwareRaster.setClip(lx + 2, viewTop, lx + lw - 18, viewTop + viewH);
		int y = viewTop + 14 - scroll;
		boolean first = true;
		for (Object r : rows) {
			if (r instanceof String) {
				if (!first) {
					y += 6;
				}
				text(Fonts.b12Full, (String) r, lx + 6, y, ORANGE);
				y += 16;
				first = false;
				continue;
			}
			Test t = (Test) r;
			boolean hover = in(mx, my, lx + 2, y - 11, lw - 20, 27) && in(mx, my, lx, viewTop, lw, viewH);
			if (hover) {
				SoftwareRaster.fillRect(lx + 2, y - 11, lw - 20, 27, SEL);
			}
			text(Fonts.p11Full, clip(Fonts.p11Full, t.title, subW), lx + 10, y, hover ? WHITE : t.failed ? GREY : RED);
			Fonts.p11Full.renderRight(JagString.of(String.valueOf(t.steps == null ? 0 : t.steps.size())), stepsR - 6, y, WHITE, 0);
			Fonts.p11Full.renderRight(JagString.of("#" + t.number), issueR, y, WHITE, 0);
			String sub = t.failed ? "Failed: back when a fix ships." : t.check;
			text(Fonts.p11Full, clip(Fonts.p11Full, sub == null ? "" : sub, subW), lx + 10, y + 12, t.failed ? FAILED_SUB : TAN);
			if (y - 11 >= viewTop - 27 && y - 11 < viewTop + viewH) {
				int top = Math.max(viewTop, y - 11), bottom = Math.min(viewTop + viewH, y + 16);
				if (bottom > top) {
					hit(lx + 2, top, lw - 20, bottom - top, () -> {
						detail = t;
						status = "";
					});
				}
			}
			y += 28;
			first = false;
		}
		if (rows.isEmpty()) {
			text(Fonts.p11Full, d == null ? "Reading the tests..." : "Nothing to " + (tab == 0 ? "check" : "verify") + " on this build.", lx + 10, viewTop + 14, GREY);
		}
		SoftwareRaster.restoreClip(clip);
		scrollbar(lx + lw - 18, ly + 2, lh - 4, content, viewH);
		int fy = ly + lh + 6;
		inset(x0 + 7, fy, w - 14, 34, CELL);
		text(Fonts.p11Full, status.isEmpty() ? "Click a test for its steps and Set up." : status, x0 + 15, fy + 21, TAN);
		Fonts.p11Full.renderRight(JagString.of("Open " + open), x0 + w - 130, fy + 21, RED, 0);
		Fonts.p11Full.renderRight(JagString.of("Failed " + (all.size() - open)), x0 + w - 74, fy + 21, GREY, 0);
		Fonts.p11Full.renderRight(JagString.of("Passed " + (d == null ? 0 : d.passed)), x0 + w - 18, fy + 21, GREEN, 0);
	}

	/** The scrollbar: arrows 773 and 788, track 792, thumb 789-791; its arrows and track move the list. */
	private static void scrollbar(int x, int y, int hh, int content, int view) {
		for (int ty = y + 16; ty < y + hh - 16; ty += 16) {
			osrsClipped(TRACK, x, ty, y + hh - 16);
		}
		int track = hh - 32;
		int th = content <= view ? track : Math.max(20, track * view / Math.max(1, content));
		int tyy = y + 16 + (content <= view ? 0 : (track - th) * scroll / Math.max(1, content - view));
		for (int ty = tyy + 5; ty < tyy + th - 5; ty += 1) {
			osrsClipped(THUMB_MIDDLE, x, ty, tyy + th - 5);
		}
		osrs(THUMB_TOP, x, tyy);
		osrs(THUMB_BOTTOM, x, tyy + th - 5);
		osrs(UP, x, y);
		osrs(DOWN, x, y + hh - 16);
		hit(x, y, 16, 16, () -> scroll = Math.max(0, scroll - 28));
		hit(x, y + hh - 16, 16, 16, () -> scroll += 28);
		hit(x, y + 16, 16, track, () -> scroll = Math.max(0, scroll + (Mouse.clickY < tyy ? -view : view)));
	}

	/** (b) A Check or Verify: what to check, its steps, where, its stats, Worn and Carried, Set up and Back. */
	private static void drawTest(Test t, int mx, int my) {
		int yy = y0 + 48;
		for (String l : wrap(Fonts.p12Full, t.check == null ? "" : t.check, w - 28)) {
			text(Fonts.p12Full, l, x0 + 14, yy, YELLOW);
			yy += 14;
		}
		int top = yy + 2, bottom = y0 + h - 46;
		int sx = x0 + 7, sw = 236;
		inset(sx, top, sw, bottom - top, PANEL);
		Fonts.b12Full.renderCenter(JagString.of("Steps"), sx + sw / 2, top + 16, ORANGE, 0);
		int y = top + 34;
		List<String> steps = t.steps == null ? new ArrayList<>() : t.steps;
		for (int i = 0; i < steps.size(); i++) {
			text(Fonts.p11Full, (i + 1) + ".", sx + 8, y, ORANGE);
			for (String l : wrap(Fonts.p11Full, steps.get(i), sw - 34)) {
				text(Fonts.p11Full, l, sx + 24, y, WHITE);
				y += 13;
			}
			y += 7;
		}
		int rx = sx + sw + 6, rw = w - sw - 20;
		inset(rx, top, rw, 32, PANEL);
		text(Fonts.p11Full, "Where", rx + 8, top + 20, ORANGE);
		// the stats from the strip's right: up to three skills, "+n" for more, then "the rest as you are" when it fits
		int n = t.stats == null ? 0 : Math.min(3, t.stats.size()), more = t.stats != null && t.stats.size() > 3 ? 20 : 0;
		String rest = n == 0 ? "as you are" : "the rest as you are";
		int restW = width(Fonts.p11Full, rest) + 8, statsW = 34 + n * 50 + more;
		if (statsW + restW + 160 > rw) {
			restW = 0; // no room beside the place: the skills alone
		}
		int stx = rx + rw - 8 - statsW - restW;
		text(Fonts.p11Full, clip(Fonts.p11Full, t.where == null ? "anywhere" : t.where, stx - (rx + 50) - 10), rx + 50, top + 20, WHITE);
		text(Fonts.p11Full, "Stats", stx, top + 20, ORANGE);
		int sxx = stx + 34, shown = 0;
		if (t.stats != null) {
			for (Map.Entry<String, Number> e : t.stats.entrySet()) {
				if (shown == 3) {
					text(Fonts.p11Full, "+" + (t.stats.size() - 3), sxx, top + 21, YELLOW);
					sxx += more;
					break;
				}
				Integer icon = SKILL_ICONS.get(e.getKey().toLowerCase());
				if (icon != null) {
					Sprite sp = loaded(icon);
					if (sp != null) {
						sp.render(sxx, top + 4);
					}
				}
				text(Fonts.p11Full, String.valueOf(e.getValue().intValue()), sxx + 26, top + 21, YELLOW);
				sxx += 50;
				shown++;
			}
		}
		if (restW > 0) {
			text(Fonts.p11Full, rest, sxx, top + 20, GREY);
		}
		int rows = (Math.min(28, slots(t.carried).size()) + 3) / 4;
		int py = top + 38, ph = Math.max(230, Math.min(30 + rows * 36, bottom - py - 28)), pw = (rw - 10) / 2; // a full backpack's seven rows fit
		inset(rx, py, pw, ph, CELL);
		inset(rx + pw + 10, py, rw - pw - 10, ph, CELL);
		Fonts.b12Full.renderCenter(JagString.of("Worn"), rx + pw / 2, py + 16, ORANGE, 0);
		Fonts.b12Full.renderCenter(JagString.of("Carried"), rx + pw + 10 + (rw - pw - 10) / 2, py + 16, ORANGE, 0);
		worn(t.worn, rx + (pw - AcademyOsrsUi.GRID_W) / 2, py + 26);
		carried(t.carried, rx + pw + 10 + ((rw - pw - 10) - 4 * 42) / 2, py + 26, rows > 1 ? Math.min(36, (ph - 62) / (rows - 1)) : 36);
		int ny = py + ph + 14;
		String note = !t.settable ? (t.on != null ? "This one is on " + t.on + ": go there and check it; nothing is set up here." : "Nothing to set up.")
			: "Set up saves your Beta character, gives you this and takes you there. A result, End test or a logout puts your character back.";
		for (String l : wrap(Fonts.p11Full, note, rw)) {
			text(Fonts.p11Full, l, rx, ny, GREY);
			ny += 12;
		}
		if (!status.isEmpty()) {
			text(Fonts.p11Full, clip(Fonts.p11Full, status, rw), rx, ny + 4, ORANGE);
		}
		text(Fonts.p11Full, "Issue #" + t.number + (t.covers == null ? "" : ", covers " + t.covers), x0 + 14, y0 + h - 22, GREY);
		int by0 = y0 + h - 38;
		if (t.settable) {
			button(x0 + w - 220, by0, 88, 23, "Set up", true, mx, my, () -> setUp(t));
		}
		button(x0 + w - 122, by0, 88, 23, "Back", false, mx, my, () -> {
			detail = null;
			status = "";
		});
	}

	/** Worn as the worn tab shows it: OSRS's slot faces, their silhouettes and the bars between them, the items over. */
	private static void worn(List<Obj> items, int gx, int gy) {
		sprite(Faces.wornGrid(), gx, gy);
		if (items == null) {
			return;
		}
		for (Obj o : items) {
			for (int[] s : AcademyOsrsUi.SLOTS) {
				if (s[0] == o.slot) {
					SoftwareRaster.fillRect(gx + s[1] + 2, gy + s[2] + 2, 32, 32, 0x3e3529); // the silhouette under the item hidden, as the tab hides it
					item(o, gx + s[1] + 2, gy + s[2] + 2);
				}
			}
		}
	}

	/** Carried as the backpack shows it: four to a row, 42 x [dy] apart (36, as the backpack, while the box has room). */
	private static void carried(List<Obj> items, int gx, int gy, int dy) {
		List<Obj> slots = slots(items);
		for (int i = 0; i < Math.min(28, slots.size()); i++) {
			item(slots.get(i), gx + (i % 4) * 42, gy + (i / 4) * dy);
		}
	}

	/** The backpack's slots: what does not stack takes a slot each, as the setup places it. */
	private static List<Obj> slots(List<Obj> items) {
		List<Obj> slots = new ArrayList<>();
		if (items == null) {
			return slots;
		}
		for (Obj o : items) {
			if (o.count > 1 && ObjTypeList.get(o.id).stackable != 1) {
				for (int k = 0; k < o.count; k++) {
					Obj one = new Obj();
					one.id = o.id;
					one.count = 1;
					slots.add(one);
				}
			} else {
				slots.add(o);
			}
		}
		return slots;
	}

	private static void item(Obj o, int x, int y) {
		boolean stack = o.count > 1 || ObjTypeList.get(o.id).stackable == 1;
		Sprite s = Inv.getObjectSprite(1, o.id, stack, o.count, 3153952);
		if (s != null) {
			s.render(x, y);
		}
		if (o.count > 1) {
			String n = o.count >= 10_000_000 ? o.count / 1_000_000 + "M" : o.count >= 100_000 ? o.count / 1000 + "K" : String.valueOf(o.count);
			Fonts.p11Full.renderLeft(JagString.of(n), x, y + 9, o.count >= 10_000_000 ? 0x00ff80 : o.count >= 100_000 ? WHITE : YELLOW, 0);
		}
	}

	/** (d) Help reproduce: the reports on the left; the chosen one's text, recorded steps and setup on the right. */
	private static void drawReproduce(int mx, int my) {
		List<Test> all = list(2);
		text(Fonts.p11Full, "Reports nobody could make happen again on the test world. Set one up and try.", x0 + 12, y0 + 74, YELLOW);
		int lx = x0 + 7, ly = y0 + 84, lw = 246, lh = h - 84 - 46;
		inset(lx, ly, lw, lh, PANEL);
		text(Fonts.p11Full, "Report", lx + 6, ly + 13, ORANGE);
		Fonts.p11Full.renderRight(JagString.of("Issue"), lx + lw - 8, ly + 13, ORANGE, 0);
		SoftwareRaster.fillRect(lx + 2, ly + 18, lw - 4, 1, RULE_INNER);
		chosenReport = Math.max(0, Math.min(chosenReport, all.size() - 1));
		int y = ly + 32;
		for (int i = 0; i < all.size() && y < ly + lh - 10; i++) {
			Test t = all.get(i);
			boolean sel = i == chosenReport, hover = in(mx, my, lx + 2, y - 11, lw - 4, 26);
			if (sel || hover) {
				SoftwareRaster.fillRect(lx + 2, y - 11, lw - 4, 26, SEL);
			}
			text(Fonts.p11Full, clip(Fonts.p11Full, t.title, lw - 56), lx + 6, y, sel ? WHITE : RED);
			Fonts.p11Full.renderRight(JagString.of("#" + t.number), lx + lw - 8, y, WHITE, 0);
			text(Fonts.p11Full, filed(t), lx + 6, y + 12, GREY);
			int k = i;
			hit(lx + 2, y - 11, lw - 4, 26, () -> {
				chosenReport = k;
				status = "";
			});
			y += 28;
		}
		if (all.isEmpty()) {
			text(Fonts.p11Full, "None to reproduce now.", lx + 6, ly + 32, GREY);
		}
		int rx = lx + lw + 8, rw = w - (rx - x0) - 7;
		inset(rx, ly, rw, lh, PANEL);
		if (!all.isEmpty()) {
			Test t = all.get(chosenReport);
			text(Fonts.b12Full, clip(Fonts.b12Full, t.title, rw - 60), rx + 8, ly + 18, ORANGE);
			Fonts.p11Full.renderRight(JagString.of("#" + t.number), rx + rw - 8, ly + 18, GREY, 0);
			text(Fonts.p11Full, filed(t) + ". Not reproduced on the test world.", rx + 8, ly + 31, GREY);
			int yy = ly + 48;
			text(Fonts.p11Full, "What they saw", rx + 8, yy, ORANGE);
			yy += 13;
			List<String> said = wrap(Fonts.p11Full, t.check == null ? "" : t.check.replace('\n', ' '), rw - 20);
			for (int i = 0; i < Math.min(5, said.size()); i++) {
				text(Fonts.p11Full, said.get(i), rx + 12, yy, WHITE);
				yy += 12;
			}
			yy += 6;
			text(Fonts.p11Full, "Steps, from their recorded actions", rx + 8, yy, ORANGE);
			yy += 13;
			List<String> steps = t.steps == null ? new ArrayList<>() : t.steps;
			if (steps.isEmpty()) {
				text(Fonts.p11Full, "None recorded: it was filed off Beta. The report says what they did.", rx + 12, yy, GREY);
				yy += 12;
			}
			for (int i = 0; i < Math.min(8, steps.size()); i++) {
				text(Fonts.p11Full, (i + 1) + ".", rx + 12, yy, ORANGE);
				text(Fonts.p11Full, clip(Fonts.p11Full, steps.get(i), rw - 40), rx + 28, yy, WHITE);
				yy += 12;
			}
			yy += 6;
			text(Fonts.p11Full, "Set up gives", rx + 8, yy, ORANGE);
			yy += 13;
			String gives = t.settable ? "Their character as it was when they filed: its stats, worn and carried items, bank, quests and place. Your own Beta character comes back afterwards."
				: "Nothing to set up: their state was not kept. Try it as you are.";
			for (String l : wrap(Fonts.p11Full, gives, rw - 20)) {
				text(Fonts.p11Full, l, rx + 12, yy, WHITE);
				yy += 12;
			}
			int by0 = ly + lh - 34;
			text(Fonts.p11Full, status.isEmpty() ? "Reproduced sends your recording to the issue." : clip(Fonts.p11Full, status, rw - 20), rx + 8, by0 - 12, status.isEmpty() ? GREY : ORANGE);
			if (t.settable) {
				button(rx + 10, by0, 92, 23, "Set up", false, mx, my, () -> setUp(t));
			}
			iconButton(rx + 115, by0, 130, 23, TICK, "Reproduced", mx, my, () -> reproduce(t, true));
			iconButton(rx + 253, by0, 146, 23, CROSS, "Couldn't reproduce", mx, my, () -> reproduce(t, false));
		}
		text(Fonts.p11Full, "Kinds: Check (new work to look at), Verify a fix (a fix that shipped), Help reproduce (a report nobody could repeat).", x0 + 12, y0 + h - 22, GREY);
	}

	private static String filed(Test t) {
		String age = "";
		try {
			long days = (System.currentTimeMillis() - java.time.Instant.parse(t.createdAt).toEpochMilli()) / 86_400_000L;
			age = days == 0 ? ", today" : days == 1 ? ", a day ago" : ", " + days + " days ago";
		} catch (Exception ignored) {
		}
		return "Filed on World " + (t.filedOn == null ? "?" : t.filedOn.matches("\\d+") ? String.valueOf(AcademyHop.number(Integer.parseInt(t.filedOn))) : t.filedOn) + age;
	}

	/**
	 * (c) The test box in the game view's top left: the steps, each with its own tick, nit and cross; Submit; End test.
	 * The title and each step wrap onto as many lines as they take, never cut short; the box is a
	 * third of the canvas wide, at least 298 and at most 420.
	 */
	private static void drawBox(AcademyTestSteps s) {
		bw = Math.max(298, Math.min(420, GameShell.canvasWidth / 3));
		List<String> title = wrap(Fonts.b12Full, s.title, bw - 60);
		List<List<String>> lines = new ArrayList<>();
		int top = 10 + title.size() * 14, rowsH = 0;
		for (int i = 0; i < s.size(); i++) {
			List<String> l = wrap(Fonts.p12Full, (i + 1) + " " + s.steps.get(i), bw - 106);
			lines.add(l);
			rowsH += rowHeight(l);
		}
		bh = top + rowsH + 30;
		bx = 5;
		by = 25;
		if (AcademyPhone.on) { // the phone's chat is at the top left: the box goes to the bottom left, past the camera housing
			bx = AcademyPhone.insetLeft + 5;
			by = GameShell.canvasHeight - bh - 5;
		}
		SoftwareRaster.fillRectAlpha(bx, by, bw, bh, BOX, 156);
		SoftwareRaster.drawRectAlpha(bx, by, bw - 1, bh - 1, 0x38312a, 218);
		SoftwareRaster.drawRectAlpha(bx + 1, by + 1, bw - 3, bh - 3, 0x54493c, 218);
		hit(bx, by, bw, bh, () -> { });
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		for (int k = 0; k < title.size(); k++) {
			text(Fonts.b12Full, title.get(k), bx + 6, by + 15 + k * 14, WHITE);
		}
		Fonts.p11Full.renderRight(JagString.of("#" + s.issue), bx + bw - 8, by + 14, GREY, 0);
		int ry = by + top;
		for (int i = 0; i < s.size(); i++) {
			int step = i, r = s.result(i), rowH = rowHeight(lines.get(i));
			if (i == s.chosen()) {
				SoftwareRaster.fillRectAlpha(bx + 3, ry, bw - 6, rowH, 0x2a4a72, 150);
			}
			int colour = r == AcademyTestSteps.PASS ? 0x00ff00 : r == AcademyTestSteps.NIT ? NIT : r == AcademyTestSteps.FAIL ? WHITE : i == s.chosen() ? WHITE : GREY;
			for (int k = 0; k < lines.get(i).size(); k++) {
				text(Fonts.p12Full, lines.get(i).get(k), bx + 6, ry + 15 + k * 13, colour);
			}
			hit(bx + 3, ry, bw - 96, rowH, () -> {
				s.choose(step);
				changed();
			});
			int[] kinds = {AcademyTestSteps.PASS, AcademyTestSteps.NIT, AcademyTestSteps.FAIL};
			for (int k = 0; k < 3; k++) {
				int cx = bx + bw - 88 + k * 28, kind = kinds[k];
				resultButton(cx, ry + 1, kind, r, in(mx, my, cx, ry + 1, 25, 20));
				hit(cx, ry + 1, 25, 20, () -> mark(step, kind));
			}
			ry += rowH;
		}
		int fy = by + bh - 25;
		boolean ready = s.complete() && !sending;
		button(bx + bw - 90, fy, 82, 20, "Submit", ready, mx, my, ready ? AcademyTests::submit : () -> status = "Give every step a tick, nit or cross first.");
		Fonts.p11Full.renderLeft(JagString.of("End test"), bx + 8, fy + 14, in(mx, my, bx + 6, fy, 50, 20) ? WHITE : ORANGE, 0);
		hit(bx + 6, fy, 50, 20, AcademyTests::endTest);
		if (!status.isEmpty() && !open) {
			text(Fonts.p11Full, clip(Fonts.p11Full, status, bw - 150), bx + 62, fy + 14, ORANGE);
		}
	}

	/** A step's row: 22 px for one line (its buttons' height), 13 more for each line after. */
	static int rowHeight(List<String> lines) {
		return 22 + 13 * Math.max(0, lines.size() - 1);
	}

	/** A result's button: the game's face, the tick, the word nit or the cross; the chosen one red-faced, the others dimmed. */
	private static void resultButton(int x, int y, int kind, int chosen, boolean hover) {
		boolean on = kind == chosen, dim = chosen != AcademyTestSteps.NONE && !on;
		Sprite face = Faces.button(on ? FACE_ON : FACE, 25, 20);
		if (face == null) {
			return;
		}
		if (dim) {
			face.renderAlpha(x, y, 110);
		} else {
			face.render(x, y);
		}
		int alpha = dim && !hover ? 110 : 256;
		if (kind == AcademyTestSteps.PASS || kind == AcademyTestSteps.FAIL) {
			Sprite icon = loaded(SpriteLoader.OSRS_BASE + (kind == AcademyTestSteps.PASS ? TICK : CROSS));
			if (icon != null) {
				int iw = kind == AcademyTestSteps.PASS ? 13 : 14;
				int ix = x + (25 - iw) / 2, iy = y + (20 - iw) / 2;
				if (alpha < 256) {
					icon.renderAlpha(ix, iy, iw, iw, alpha);
				} else {
					icon.renderResized(ix, iy, iw, iw);
				}
			}
		} else {
			Fonts.p11Full.renderCenter(JagString.of("nit"), x + 13, y + 14, dim && !hover ? 0x8a7a40 : NIT, 0);
		}
	}

	private static void button(int x, int y, int ww, int hh, String label, boolean red, int mx, int my, Runnable act) {
		boolean hover = in(mx, my, x, y, ww, hh);
		sprite(Faces.button(red ? FACE_ON : FACE, ww, hh), x, y);
		Fonts.p12Full.renderCenter(JagString.of(label), x + ww / 2, y + hh / 2 + 5, hover ? WHITE : ORANGE, 0);
		hit(x, y, ww, hh, act);
	}

	private static void iconButton(int x, int y, int ww, int hh, int icon, String label, int mx, int my, Runnable act) {
		boolean hover = in(mx, my, x, y, ww, hh);
		sprite(Faces.button(FACE_ON, ww, hh), x, y);
		Sprite s = loaded(SpriteLoader.OSRS_BASE + icon);
		int iw = icon == TICK ? 17 : 20;
		if (s != null) {
			s.render(x + 8, y + (hh - iw) / 2);
		}
		Fonts.p11Full.renderCenter(JagString.of(label), x + 8 + iw + (ww - 8 - iw) / 2, y + hh / 2 + 4, hover ? WHITE : ORANGE, 0);
		hit(x, y, ww, hh, act);
	}

	/** OSRS's sunk panel: a darker fill with the two-tone rule round it. */
	private static void inset(int x, int y, int ww, int hh, int fill) {
		SoftwareRaster.fillRect(x, y, ww, hh, fill);
		SoftwareRaster.drawRect(x, y, ww, hh, RULE_OUTER);
		SoftwareRaster.drawRect(x + 1, y + 1, ww - 2, hh - 2, RULE_INNER);
	}

	private static void text(Font f, String s, int x, int y, int colour) {
		f.renderLeft(JagString.of(plain(s)), x, y, colour, 0);
	}

	/** The game's fonts have no curly quotes or dashes. */
	static String plain(String s) {
		return s.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"').replace('–', '-').replace('—', '-').replace("…", "...");
	}

	private static int width(Font f, String s) {
		return f.getStringWidth(JagString.of(plain(s)));
	}

	static String clip(Font f, String s, int ww) {
		s = plain(s);
		if (width(f, s) <= ww) {
			return s;
		}
		while (!s.isEmpty() && width(f, s + "...") > ww) {
			s = s.substring(0, s.length() - 1);
		}
		return s.replaceAll("[ ,.;:]+$", "") + "...";
	}

	static List<String> wrap(Font f, String s, int ww) {
		List<String> out = new ArrayList<>();
		String line = "";
		for (String word : plain(s).split(" ")) {
			String next = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && width(f, next) > ww) {
				out.add(line);
				line = word;
			} else {
				line = next;
			}
		}
		if (!line.isEmpty()) {
			out.add(line);
		}
		return out;
	}

	private static boolean sprite(Sprite s, int x, int y) {
		if (s == null) {
			return false;
		}
		s.render(x, y);
		return true;
	}

	private static void osrs(int id, int x, int y) {
		Sprite s = loaded(SpriteLoader.OSRS_BASE + id);
		if (s != null) {
			s.render(x, y);
		}
	}

	private static void osrsClipped(int id, int x, int y, int bottom) {
		Sprite s = loaded(SpriteLoader.OSRS_BASE + id);
		if (s == null) {
			return;
		}
		int[] clip = new int[4];
		SoftwareRaster.saveClip(clip);
		SoftwareRaster.setClip(Math.max(clip[0], x), Math.max(clip[1], y), Math.min(clip[2], x + s.width), Math.min(clip[3], bottom));
		s.render(x, y);
		SoftwareRaster.restoreClip(clip);
	}

	private static final Map<Integer, Sprite> sprites = new java.util.HashMap<>();

	private static Sprite loaded(int id) {
		return sprites.computeIfAbsent(id, k -> SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, k));
	}

	/** The faces composed from OSRS's pieces, each size once, under ids of their own from [BASE]. */
	static final class Faces {
		static final int BASE = 31900;
		private static final Map<String, Integer> ids = new java.util.HashMap<>();

		private static Sprite get(String key, int ww, int hh, java.util.function.Consumer<SoftwareSprite> paint) {
			Integer id = ids.computeIfAbsent(key, k -> BASE + ids.size());
			AcademyOsrsUi.face(id, ww, hh, paint);
			Object s = Component.sprites.get(id);
			return s instanceof Sprite ? (Sprite) s : null;
		}

		static Sprite window(int ww, int hh) {
			return get("window " + ww + "x" + hh, ww, hh, AcademyOsrsUi::window);
		}

		/** OSRS's button face [face] (812, or 813 lit), nine-sliced to [ww] x [hh] with 4 px corners. */
		static Sprite button(int face, int ww, int hh) {
			return get("button " + face + " " + ww + "x" + hh, ww, hh, s -> nine(s, AcademyOsrsUi.piece(face), 4));
		}

		/** The Tests orb: the XP button's face [face] (1196-1199) with its letters painted out in the face's own colour and
		 *  the cache's tick (1210) in the middle. */
		static Sprite orb(int face) {
			return get("orb " + face, ORB, ORB, s -> {
				SoftwareSprite p = AcademyOsrsUi.piece(face);
				AcademyOsrsUi.blit(s, p, 0, 0);
				int fill = p.pixels[4 * p.width + ORB / 2]; // the face above the letters
				for (int y = 8; y < 18; y++) {
					for (int x = 4; x < 23; x++) {
						s.pixels[y * s.width + x] = fill;
					}
				}
				AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(TICK), 5, 5);
			});
		}

		/** Tutorial Island's yellow hint arrow (the head hints' default, 1), turned to point right. */
		private static SoftwareSprite hint;

		static Sprite arrowRight() {
			if (hint == null) {
				SoftwareSprite[] hints = SpriteLoader.loadSoftwareSprites(Sprites.hintHeadId, InterfaceList.spriteProvider);
				if (hints == null || hints.length <= ARROW || hints[ARROW] == null) {
					return null;
				}
				hint = hints[ARROW];
			}
			SoftwareSprite a = hint;
			return get("arrow right", a.height, a.width, s -> {
				for (int y = 0; y < a.height; y++) {
					for (int x = 0; x < a.width; x++) {
						s.pixels[x * s.width + y] = a.pixels[y * a.width + x]; // its tip, at the bottom, to the right
					}
				}
			});
		}

		/** The worn tab's grid: the bars, the slots' faces (170) and their silhouettes, at OSRS's places. */
		static Sprite wornGrid() {
			return get("worn", AcademyOsrsUi.GRID_W, AcademyOsrsUi.GRID_H, s -> {
				AcademyOsrsUi.tileY(s, AcademyOsrsUi.piece(172), 56 + 13, 18, 18 + 124);
				AcademyOsrsUi.tileY(s, AcademyOsrsUi.piece(172), 13, 114, 114 + 45);
				AcademyOsrsUi.tileY(s, AcademyOsrsUi.piece(172), 112 + 13, 114, 114 + 45);
				AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(173), 35, 35 + 78, 77 + 13);
				AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(173), 50, 50 + 48, 38 + 13);
				for (int[] slot : AcademyOsrsUi.SLOTS) {
					AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(SLOT), slot[1], slot[2]);
					AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(slot[3]), slot[1] + 2, slot[2] + 2);
				}
			});
		}

		/** One sprite nine-sliced: its corners kept, its edges and middle tiled. */
		static void nine(SoftwareSprite s, SoftwareSprite p, int e) {
			int sw = p.width, sh = p.height;
			for (int y = 0; y < s.height; y++) {
				int py = y < e ? y : y >= s.height - e ? sh - (s.height - y) : e + (y - e) % Math.max(1, sh - 2 * e);
				for (int x = 0; x < s.width; x++) {
					int px = x < e ? x : x >= s.width - e ? sw - (s.width - x) : e + (x - e) % Math.max(1, sw - 2 * e);
					int v = p.pixels[py * sw + px];
					if (v != 0) {
						s.pixels[y * s.width + x] = v;
					}
				}
			}
		}
	}
}
