package rt4;

import java.awt.Frame;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * academy: the game window opens where it stood and as large as it was when the game was last closed, on Windows, Mac
 * and Linux alike. The window's place, its size without the side panel (which adds its own width again as it opens:
 * ClientUI.resized) and whether it was maximised are kept in academy-window.json beside academy-settings.json, written
 * a moment after the window stops moving, so a game that is killed keeps them too. A maximised window remembers the size
 * it had before, for when it is restored. A saved place that is on no screen any more (a monitor unplugged) is not
 * used: the window keeps its size, cut to the screen, and is centred. An update's own restart (AcademyRelaunch's
 * handoff) still wins, and a driven test client and the phone (one window, the screen's) are left alone.
 */
public final class AcademyWindow {
	static final String FILE = "academy-window.json";
	/** How much of the window must be on a screen for its saved place to be used: enough of the title bar to drag. */
	static final int GRIP_W = 120, GRIP_H = 40;
	/** How long the window must rest before its place is written. */
	private static final int REST_MS = 400;

	/** What is kept: the window's place and size when not maximised (w without the side panel), and whether it was maximised. */
	public static final class Saved {
		public int x, y, w, h;
		public boolean max;
	}

	private static final Saved last = new Saved();
	private static javax.swing.Timer rest;

	private AcademyWindow() {
	}

	/**
	 * Where the window opens for [s] on [screens] (each a screen's bounds; the first is the main one), no smaller than
	 * [minW] x [minH]: its saved place when enough of it is on a screen, else centred on the main screen; never larger
	 * than the screen it opens on. Null when nothing usable was saved.
	 */
	static Rectangle fit(Saved s, List<Rectangle> screens, int minW, int minH) {
		if (s == null || s.w <= 0 || s.h <= 0 || screens.isEmpty()) {
			return null;
		}
		Rectangle want = new Rectangle(s.x, s.y, Math.max(s.w, minW), Math.max(s.h, minH));
		Rectangle on = null;
		for (Rectangle screen : screens) {
			Rectangle grip = new Rectangle(want.x, want.y, want.width, GRIP_H).intersection(screen); // the title bar's strip
			if (grip.width >= GRIP_W && grip.height >= GRIP_H / 2 && (on == null || area(want.intersection(screen)) > area(want.intersection(on)))) {
				on = screen;
			}
		}
		if (on != null) {
			want.width = Math.min(want.width, on.width);
			want.height = Math.min(want.height, on.height);
			return want;
		}
		Rectangle main = screens.get(0);
		want.width = Math.min(want.width, main.width);
		want.height = Math.min(want.height, main.height);
		want.x = main.x + (main.width - want.width) / 2;
		want.y = main.y + (main.height - want.height) / 2;
		return want;
	}

	private static long area(Rectangle r) {
		return r.isEmpty() ? 0 : (long) r.width * r.height;
	}

	/** What [file] holds; null with no file or one that does not read. */
	static Saved load(File file) {
		if (!file.isFile() || file.length() > 4096) {
			return null;
		}
		try {
			return new com.google.gson.Gson().fromJson(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8), Saved.class);
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** [s] into [file], written whole. */
	static void save(File file, Saved s) throws IOException {
		File part = new File(file.getPath() + ".part");
		Files.write(part.toPath(), new com.google.gson.Gson().toJson(s).getBytes(StandardCharsets.UTF_8));
		try {
			Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/**
	 * [last] after the window showed [bounds] with the side panel [sidebar] wide, maximised or not: a maximised (or
	 * minimised) window keeps the place and size it had before, so restoring it gives that size back.
	 */
	static void note(Saved last, Rectangle bounds, int sidebar, int state) {
		last.max = (state & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH;
		if ((state & (Frame.MAXIMIZED_BOTH | Frame.ICONIFIED)) != 0 || bounds.width - sidebar <= 0 || bounds.height <= 0) {
			return;
		}
		last.x = bounds.x;
		last.y = bounds.y;
		last.w = bounds.width - sidebar;
		last.h = bounds.height;
	}

	private static List<Rectangle> screens() {
		List<Rectangle> out = new ArrayList<>();
		GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
		GraphicsDevice main = env.getDefaultScreenDevice();
		out.add(main.getDefaultConfiguration().getBounds());
		for (GraphicsDevice d : env.getScreenDevices()) {
			if (d != main) {
				out.add(d.getDefaultConfiguration().getBounds());
			}
		}
		return out;
	}

	/** At start: the game window put where the last game left it; false when nothing was saved (a first start) or it could not be read. */
	public static boolean restore() {
		Frame f = GameShell.frame;
		if (f == null || AcademyDriver.ENABLED || AcademyPhone.on) {
			return false;
		}
		try {
			Saved s = load(new File(FILE));
			java.awt.Insets in = f.getInsets();
			Rectangle r = fit(s, screens(), net.runelite.client.ui.ClientUI.GAME_MIN_WIDTH + in.left + in.right, net.runelite.client.ui.ClientUI.GAME_MIN_HEIGHT + in.top + in.bottom);
			if (r == null) {
				return false;
			}
			f.setBounds(r.x, r.y, r.width, r.height);
			note(last, r, 0, Frame.NORMAL);
			if (s.max) {
				f.setExtendedState(Frame.MAXIMIZED_BOTH);
				last.max = true;
			}
			return true;
		} catch (RuntimeException e) {
			System.err.println(FILE + " not used: " + e);
			return false;
		}
	}

	/** From now on the window's place and size are kept as they change. */
	public static void watch() {
		Frame f = GameShell.frame;
		if (f == null || AcademyDriver.ENABLED || AcademyPhone.on) {
			return;
		}
		rest = new javax.swing.Timer(REST_MS, e -> write());
		rest.setRepeats(false);
		f.addComponentListener(new java.awt.event.ComponentAdapter() {
			@Override
			public void componentResized(java.awt.event.ComponentEvent e) {
				changed();
			}

			@Override
			public void componentMoved(java.awt.event.ComponentEvent e) {
				changed();
			}
		});
		f.addWindowStateListener(e -> changed());
		f.addWindowListener(new java.awt.event.WindowAdapter() {
			@Override
			public void windowClosing(java.awt.event.WindowEvent e) {
				rest.stop();
				write(); // now: the game ends before the timer would
			}
		});
	}

	private static void changed() {
		Frame f = GameShell.frame;
		if (f == null || GameShell.fullScreenFrame != null || !f.isShowing()) {
			return;
		}
		synchronized (last) {
			note(last, f.getBounds(), GameShell.sidebarWidth, f.getExtendedState());
		}
		rest.restart();
	}

	private static void write() {
		try {
			synchronized (last) {
				if (last.w > 0 && last.h > 0) {
					save(new File(FILE), last);
				}
			}
		} catch (IOException | RuntimeException e) {
			System.err.println(FILE + " not written: " + e);
		}
	}
}
