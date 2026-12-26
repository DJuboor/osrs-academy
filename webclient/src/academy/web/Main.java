package academy.web;

import academy.awt.Host;
import java.awt.Canvas;
import java.awt.Screens;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSBuffer;
import org.teavm.jso.JSBufferType;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;

/**
 * The client in a web page: the desktop's classes on an AWT written small (awt/), its frame a canvas and its events the
 * page's (page.js). Its files are in memory, unpacked from files.pack before it starts.
 */
public final class Main {
	@JSFunctor
	interface Input extends JSObject {
		/** kind: 0 mouse (id, x, y, button, modifiers, clicks), 1 wheel (x, y, turn, modifiers), 2 key (id, code, char, modifiers), 3 size (w, h), 4 focus (on), 5 HD (on), 6 a finger (Touch.on), 7 a button of the phone's strip, 8 the phone's keyboard (up), 9 one of its keys (code, char), 10 the picture over a page loaded anew is dismissed. */
		void on(int kind, int a, int b, int c, int d, int e, int f);
	}

	@JSFunctor
	interface Bytes extends JSObject {
		void on(byte[] b);
	}

	@JSFunctor
	interface Ask extends JSObject {
		int of(int what, int x, int y);
	}

	@JSFunctor
	interface Said extends JSObject {
		void of(String kind, String text);
	}

	@JSBody(params = {"input", "ask", "said"}, script = "academyInput(input, ask, said);")
	private static native void listen(Input input, Ask ask, Said said);

	@JSBody(params = "line", script = "academyPhone.said(line);")
	private static native void told(String line);

	/** A report from the phone's sheet, with the game's screen as it is behind it. */
	private static void report(String kind, String text) {
		if (rt4.client.gameState != 30) {
			told("Log in first: a report goes with your character.");
			return;
		}
		int w = Host.width, h = Host.height;
		int[] screen = java.util.Arrays.copyOf(Host.surface(), w * h);
		if (rt4.AcademyStretch.pageEnlarges && place(w, h)) { // the page enlarges the game: the window's pixels hold it at its own size
			int[] game = new int[gameW * gameH];
			for (int row = 0; row < gameH; row++) {
				System.arraycopy(screen, (gameY + row) * w + gameX, game, row * gameW, gameW);
			}
			screen = game;
			w = gameW;
			h = gameH;
		}
		rt4.AcademyBugReport.submit(kind, text, screen, w, h, (ok, line) -> told(ok ? "" : line));
	}

	@JSBody(params = {"pixels", "w", "h"}, script = "academyFrame(pixels, w, h);")
	private static native void frame(@JSBuffer(JSBufferType.UINT8) ByteBuffer pixels, int w, int h);

	@JSBody(params = {"name", "done"}, script = "academyFile(name).then(done, function(e) { console.error(e); done(null); });")
	private static native void fetch(String name, Bytes done);

	/** A file of the page's folder. */
	static byte[] file(String name) throws IOException {
		Later<byte[]> got = new Later<>();
		fetch(name, b -> new Thread(() -> got.set(b)).start());
		byte[] b = got.get();
		if (b == null) {
			throw new java.io.FileNotFoundException(name);
		}
		return b;
	}

	/** files.pack: for each file its name's length and name, its length and bytes (big-endian ints). */
	private static void unpack(byte[] pack, File home, Set<String> own) throws IOException {
		ByteBuffer b = ByteBuffer.wrap(pack);
		while (b.hasRemaining()) {
			byte[] name = new byte[b.getInt()];
			b.get(name);
			byte[] data = new byte[b.getInt()];
			b.get(data);
			File f = new File(home, new String(name, "UTF-8"));
			f.getParentFile().mkdirs();
			write(f, data);
			own.add(f.getPath());
		}
	}

	static void write(File f, byte[] data) throws IOException {
		try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
			out.write(data);
		}
	}

	@JSFunctor
	interface Done extends JSObject {
		void on();
	}

	@JSBody(params = "done", script = "academyShown(done);")
	private static native void shown(Done done);

	private static Later<Boolean> last;

	/**
	 * Waits until the browser has shown the frame before this one. The game and the browser take turns in one thread, and a
	 * game that always has more to do left it none: it drew 35 frames a second, of which the screen saw one.
	 */
	private static void turn() {
		if (last != null) {
			last.get();
		}
		if (!playing && rt4.client.gameState == 30) {
			playing = true;
			rest();
		}
		if (covered) {
			uncover();
		}
		if (taking && asked) {
			int state = rt4.client.gameState;
			if (rt4.AcademyRejoin.drawn(state == 30 && rt4.InterfaceList.topLevelInterface != -1)) {
				give(true);
			} else if (state == 1000 || state == 10 && !rt4.AcademyHandover.waits()) {
				give(false);
			}
		}
		Later<Boolean> now = last = new Later<>();
		shown(() -> new Thread(() -> now.set(true)).start());
	}

	private static boolean playing;

	@JSFunctor
	interface Answer extends JSObject {
		void on(boolean yes);
	}

	@JSBody(params = {"account", "character", "world", "view", "stays"}, script = "academyAnew.go({ account, character, world, view }).then(stays, function(e) { console.error(e); stays(false); });")
	private static native void anew(String account, String character, String world, String view, Answer stays);

	@JSBody(params = "what", script = "return academyAnew.was ? academyAnew.was[what] : null;")
	private static native String was(String what);

	@JSBody(script = "academyAnew.end();")
	private static native void arrived();

	@JSFunctor
	interface Give extends JSObject {
		void on(Told done);
	}

	@JSFunctor
	interface Told extends JSObject {
		void on(String text);
	}

	@JSFunctor
	interface World extends JSObject {
		int id();
	}

	/** What the page around this one asks of the game in it (page.js academyShell): its world, and to give its character away. */
	@JSBody(params = {"world", "give"}, script = "academyGame.world = world; academyGame.give = give;")
	private static native void offers(World world, Give give);

	/** The world of the game this page is to take over (page.js academyShell), or 0. */
	@JSBody(script = "return academyGame.from ? academyGame.from.world() : 0;")
	private static native int takesFrom();

	@JSBody(params = "done", script = "academyGame.from.give(done);")
	private static native void asks(Told done);

	/** This page has the game and has drawn it, or never will. */
	@JSBody(params = "yes", script = "academyGame.took(yes);")
	private static native void took(boolean yes);

	private static boolean taking, asked;

	/** Loaded behind a running game to take it over (rt4.AcademyHandover): on its world, once the title screen is ready. */
	private static void takeOver(int world) {
		taking = true;
		rt4.AcademyRejoin.coveredByPage("0,0,0,"); // no title music under the other one's game
		rt4.AcademyHandover.whenReady(() -> {
			if (world != rt4.AcademyHop.currentWorld() && rt4.AcademyHop.hop(world) != null) {
				give(false);
				return;
			}
			rt4.AcademyHandover.whenReady(() -> asks(text -> new Thread(() -> rt4.AcademyRuneLite.clientThreadLater(() -> {
				if (text == null) {
					give(false);
				} else {
					rt4.AcademyHandover.take(text);
					asked = true;
				}
			})).start()));
		});
	}

	private static void give(boolean yes) {
		taking = false;
		if (yes) {
			rt4.AcademyHandover.shown();
		}
		took(yes);
		rt4.AcademyRejoin.uncoveredByPage();
	}

	private static boolean covered; // this page was loaded anew under a player (page.js academyAnew): its picture of their game is over the client

	/** That picture goes once the game has been drawn under it with its interface there, or the login has come to nothing. */
	private static void uncover() {
		int state = rt4.client.gameState;
		if (rt4.AcademyRejoin.drawn(state == 30 && rt4.InterfaceList.topLevelInterface != -1) || state == 1000 || state == 10 && !rt4.AcademyLogin.resuming()) {
			covered = false;
			arrived();
			rt4.AcademyRejoin.uncoveredByPage();
		}
	}

	/** The login the page before this one left (page.js academyAnew), for the client to pick up as after a desktop's relaunch. */
	private static void resume() {
		if (was("account") == null) {
			return;
		}
		rt4.AcademyRelaunch.Handoff h = new rt4.AcademyRelaunch.Handoff();
		h.account = was("account");
		h.character = was("character");
		h.world = Integer.parseInt(was("world"));
		rt4.AcademyUpdate.handoff = h;
		rt4.AcademyRejoin.coveredByPage(was("view"));
		covered = true;
	}

	/** In the game: the rest of its cache is fetched, which someone who only looks at the title screen never needs. */
	@JSBody(script = "academyCache.rest();")
	private static native void rest();

	private static int width, height, leastWidth, leastHeight;

	@JSBody(params = {"w", "h"}, script = "academyWindow.atLeast(w, h);")
	private static native void least(int w, int h);

	/** Between two frames: the window takes the page's size, so that no frame is half of one size and half of another. */
	private static void between() {
		if (width > 0) {
			Host.width = width;
			Host.height = height;
			width = 0;
		}
		java.awt.Frame f = rt4.GameShell.frame;
		if (f != null && f.isMinimumSizeSet()) {
			java.awt.Dimension d = f.getMinimumSize();
			if (d.width != leastWidth || d.height != leastHeight) {
				least(leastWidth = d.width, leastHeight = d.height);
			}
		}
	}

	private static ByteBuffer shown;

	@JSBody(script = "return academySoft.start();")
	private static native boolean cardStart();

	@JSBody(params = {"pixels", "gw", "gh", "x", "y", "sw", "sh", "w", "h", "stale"}, script = "return academySoftFrame(pixels, gw, gh, x, y, sw, sh, w, h, stale);")
	private static native boolean card(@JSBuffer(JSBufferType.UINT8) ByteBuffer pixels, int gw, int gh, int x, int y, int sw, int sh, int w, int h, boolean stale);

	/** Where the game is in the window's pixels, at its own size, and the size the page shows it at (Stretched Mode's). */
	private static int gameX, gameY, gameW, gameH, shownW, shownH, windowW, windowH;
	/** Which canvas the game's last frame went to under the panels': the card's for a software frame, or HD's. The page lays out the one that takes over. */
	private static final int CARD = 1, HD = 2;
	private static int by;

	private static boolean place(int w, int h) {
		java.awt.Component game = rt4.GameShell.canvas;
		if (game == null) {
			return false;
		}
		java.awt.Point at = game.getLocationOnScreen();
		gameX = at.x;
		gameY = at.y;
		shownW = game.getWidth();
		shownH = game.getHeight();
		// the canvas is the game's own size unless Stretched Mode shows it enlarged
		boolean stretched = rt4.AcademyStretch.scale != 1.0;
		gameW = stretched ? Math.min(rt4.GameShell.canvasWidth, shownW) : shownW;
		gameH = stretched ? Math.min(rt4.GameShell.canvasHeight, shownH) : shownH;
		return gameX >= 0 && gameY >= 0 && gameW > 0 && gameH > 0 && gameX + gameW <= w && gameY + gameH <= h;
	}

	/**
	 * The frame through the graphics card (page.js academySoft): the game's part of the window alone is handed over, at its own
	 * size, and the panels go to their canvas over it when they change, as in HD. False: the card is not to be had (any more).
	 */
	private static boolean card(int[] pixels, int w, int h) {
		if (!place(w, h)) {
			return false;
		}
		if (shown == null || shown.capacity() < gameW * gameH * 4) {
			shown = ByteBuffer.allocateDirect(gameW * gameH * 4).order(ByteOrder.LITTLE_ENDIAN);
		}
		java.nio.IntBuffer into = shown.asIntBuffer();
		if (gameX == 0 && gameW == w) {
			into.put(pixels, gameY * w, gameW * gameH);
		} else {
			for (int row = 0; row < gameH; row++) {
				into.put(pixels, (gameY + row) * w + gameX, gameW);
			}
		}
		int now = Screens.changes();
		boolean stale = now != drawn || by != CARD || w != windowW || h != windowH;
		if (!card(shown, gameW, gameH, gameX, gameY, shownW, shownH, w, h, stale)) {
			rt4.AcademyStretch.page(false); // the client enlarges for itself from its next frame
			return false;
		}
		if (stale) {
			drawn = now;
			by = CARD;
			windowW = w;
			windowH = h;
			panels();
		}
		return true;
	}

	private static void present(int[] pixels, int w, int h) {
		turn();
		if (rt4.AcademyStretch.pageEnlarges && card(pixels, w, h)) {
			between();
			return;
		}
		if (shown == null || shown.capacity() < w * h * 4) {
			shown = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.LITTLE_ENDIAN);
		}
		java.nio.IntBuffer into = shown.asIntBuffer();
		into.put(pixels, 0, w * h);
		Screens.over(into, w, h);
		frame(shown, w, h);
		drawn = -1;
		between();
	}

	@JSBody(params = {"x", "y", "w", "h", "stale"}, script = "academyHd(x, y, w, h, stale);")
	private static native void hd(int x, int y, int w, int h, boolean stale);

	@JSBody(params = {"pixels", "x", "y", "w", "h"}, script = "academyPanel(pixels, x, y, w, h);")
	private static native void panel(@JSBuffer(JSBufferType.UINT8) ByteBuffer pixels, int x, int y, int w, int h);

	/** Which picture of the panels is on the page in HD (Screens.changes); -1 for none, a software frame. */
	private static int drawn = -1;

	/** HD has drawn a frame, its canvas at [x], [y] of the window. */
	public static void hd(int x, int y) {
		turn();
		int now = Screens.changes();
		boolean stale = now != drawn || by != HD;
		hd(x, y, Host.width, Host.height, stale);
		if (stale) {
			drawn = now;
			by = HD;
			panels();
		}
		between();
	}

	/** The panels, each to its place on the page's canvas over the game's. */
	private static void panels() {
		Screens.each((px, left, top, w, h) -> {
			ByteBuffer b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.LITTLE_ENDIAN);
			b.asIntBuffer().put(px, 0, w * h);
			panel(b, left, top, w, h);
		});
	}

	/** HD has ended: the software's frames cover its canvas. */
	public static void hdOff() {
		drawn = -1;
	}

	private static void input(int kind, int a, int b, int c, int d, int e, int f) {
		if (kind == 3) {
			width = a;
			height = b;
			return;
		}
		if (kind == 10) {
			covered = false;
			rt4.AcademyRuneLite.clientThreadLater(rt4.AcademyLogin::forgetResume);
			return;
		}
		if (kind == 11) {
			rt4.AcademyHd.lost();
			return;
		}
		Canvas game = (Canvas) rt4.GameShell.canvas;
		if (game == null) {
			return;
		}
		if (kind == 6) {
			Touch.on(a, b, c, d);
			return;
		}
		if (kind == 7) {
			Touch.button(a);
			return;
		}
		if (kind == 8) {
			Touch.keyboardUp(a == 1);
			return;
		}
		if (kind == 9) {
			Touch.key(a, (char) b);
			return;
		}
		if (kind == 5) { // as the test client's "hd on"
			rt4.AcademyRuneLite.clientThreadLater(() -> {
				rt4.DisplayMode.resizableSD = a == 0;
				rt4.DisplayMode.setWindowMode(true, a == 0 ? 0 : 2, -1, -1);
			});
			return;
		}
		if (kind == 0) {
			Screens.mouse(game, a, b, c, d, e, f);
		} else if (kind == 1) {
			Screens.wheel(game, a, b, c, d);
		} else if (kind == 2) {
			Screens.key(game, a, d, b, (char) c);
		} else {
			Screens.page(game, a == 1);
		}
	}

	public static void main(String[] args) {
		Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
			System.err.println("academy.web: thread " + t.getName() + " ended:");
			e.printStackTrace();
		});
		try {
			start(args);
		} catch (Throwable t) {
			t.printStackTrace();
		}
	}

	private static void start(String[] args) throws Exception {
		File home = new File("/client");
		home.mkdirs();
		// a file named without a folder is beside the client, as on a desktop
		((org.teavm.runtime.fs.memory.InMemoryVirtualFileSystem) org.teavm.runtime.fs.VirtualFileSystemProvider.getInstance()).setUserDir("/client");
		System.setProperty("user.home", "/client");
		System.setProperty("user.dir", "/client");
		System.setProperty("clientHomeOverride", "/client/");
		System.setProperty("os.name", "web");
		System.setProperty("os.arch", "wasm");
		System.setProperty("os.version", "1");
		System.setProperty("java.vendor", "TeaVM");
		System.setProperty("java.version", "17");
		byte[] pack = file("files.pack");
		Set<String> own = new HashSet<>(Collections.singleton("/client/config.json"));
		unpack(pack, home, own);
		write(new File(home, "config.json"), file("config.json"));
		Store.start(home, own);
		Host.width = Integer.parseInt(args[0]);
		Host.height = Integer.parseInt(args[1]);
		Host.screen = Main::present;
		Page page = new Page();
		Host.desk = page;
		Host.text = page;
		Host.audio = page;
		if (args.length <= 2 && cardStart()) { // a computer's browser with WebGL 2: the page enlarges Stretched Mode's picture
			rt4.AcademyStretch.pageEnlarges = true;
		}
		if (args.length > 2) { // a phone or a tablet: the game's pixels to one of the page's, the left and the corner it keeps clear
			Touch.start(Double.parseDouble(args[2]), Integer.parseInt(args[3]), Integer.parseInt(args[4]));
		}
		listen((k, a, b, c, d, e, f) -> new Thread(() -> input(k, a, b, c, d, e, f)).start(), Touch::ask, (kind, text) -> new Thread(() -> report(kind, text)).start());
		rt4.AcademyRejoin.anew = who -> {
			Later<Boolean> stays = new Later<>();
			anew(who[0], who[1], who[2], rt4.AcademyRejoin.view(), yes -> new Thread(() -> stays.set(yes)).start());
			return stays.get(); // never comes when the page goes
		};
		offers(rt4.AcademyHop::currentWorld, done -> new Thread(() -> rt4.AcademyHandover.give(done::on)).start());
		int world = takesFrom();
		if (world != 0) {
			takeOver(world);
		} else {
			resume();
		}
		System.out.println("academy.web: files in place, starting the client");
		rt4.client.main(new String[] {"--config", "/client/config.json"});
	}

	private Main() {
	}
}
