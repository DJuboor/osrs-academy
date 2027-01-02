package rt4;

import java.awt.Frame;
import java.awt.Rectangle;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * academy: a staged update (AcademyUpdate) starts under a player, who plays on. The client in the game starts the new
 * build as a second process ([start]), its window off the screen; that one loads to its title screen while the first is
 * played, takes the character over (AcademyHandover) and draws the game; then its window stands where the first one's
 * is and the first ends ([run], [show]). One that does not get that far is ended and the first plays on; the update
 * then waits for the logout (AcademyRelaunch).
 *
 * The two speak over a loopback connection that opens with a word only the child's standard input was told: the
 * game's login goes over it, and is never in a file, an argument or the environment. The new client runs from a copy of
 * the staged jar ([copy]: the very bytes whose signature was checked), so that client.jar can be replaced on Windows too,
 * and moves the staged jar in itself once the first has ended (AcademyUpdate.settle).
 */
final class AcademyTakeover {
	private static final String BEHIND = "-Dapple.awt.UIElement=true"; // a Mac program with no Dock icon that does not come to the front as it starts
	private static final String CHILD = "academy.takeover", JAR = "academy.jar", COPY = "client-run-";
	/** How long the new client may take to its title screen, and from the character's ticket to the game drawn. */
	private static final int LOAD_MS = 120_000, TAKE_MS = 25_000;
	private static final int TRIES = 3;
	private static final long AGAIN_MS = 2 * 60_000L;
	/** The update timer's last part, in client loops: no new client is started that would load into the restart. */
	private static final int LATE_LOOPS = 60 * 50;
	/** Two clients run side by side for a moment: not on a computer with less memory than this. */
	private static final long MEMORY = 6L << 30;

	/** On Linux: how long the restored window may take to be on the screen, and HD then to draw the game in it anew ([anew]). */
	private static final int RESTORE_MS = 2_000, ANEW_MS = 8_000;
	/** The frames drawn whole before the other client goes. */
	static final int WHOLE = 10;

	private static final boolean LINUX = System.getProperty("os.name", "").equals("Linux");
	private static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");

	private static String build; // the sha256 the tries are for
	private static int tries;
	private static long nextAt;
	private static volatile Process process; // the new client, until it has the game or is ended
	private static volatile boolean running;

	private AcademyTakeover() {
	}

	// ---- the client in the game

	static boolean running() {
		return running;
	}

	/** Whether this computer and this window can have a second client take over at all. */
	static boolean can() {
		return !AcademyPhone.on && !AcademyWatch.on() && GameShell.frame != null && GameShell.fullScreenFrame == null && enough() && !fills(GameShell.frame);
	}

	private static boolean enough() {
		java.lang.management.OperatingSystemMXBean os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
		return os instanceof com.sun.management.OperatingSystemMXBean && ((com.sun.management.OperatingSystemMXBean) os).getTotalPhysicalMemorySize() >= MEMORY;
	}

	/** A Mac window in a full-screen space of its own: another window can't stand in its place. */
	private static boolean fills(Frame f) {
		return MAC && f.getGraphicsConfiguration() != null && f.getBounds().equals(f.getGraphicsConfiguration().getBounds());
	}

	/** Whether the player would not see it: a Mac brings the new client in front as it becomes an application of its own ([app]), so only from in front. */
	static boolean unseen() {
		return !MAC || GameShell.frame.isActive();
	}

	/** Whether the build [sha] may be tried now: three times, two minutes apart, and not into a restart. */
	static synchronized boolean due(String sha, long now, int rebootTimer) {
		if (!sha.equals(build)) {
			build = sha;
			tries = 0;
			nextAt = 0;
		}
		return !running && tries < TRIES && now >= nextAt && (rebootTimer == 0 || rebootTimer > LATE_LOOPS);
	}

	/** Starts the build [sha], whose checked bytes are [jar], from beside [client]; true once it has the game, when the caller ends this client. Not on the client's thread. */
	static boolean run(File client, byte[] jar, String sha, String[] args) {
		boolean took = false;
		try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			byte[] random = new byte[24];
			new java.security.SecureRandom().nextBytes(random);
			String word = java.util.Base64.getUrlEncoder().encodeToString(random);
			List<String> options = AcademyRelaunch.options();
			if (MAC) {
				options.add(BEHIND);
			}
			List<String> command = AcademyRelaunch.dock(command(AcademyRelaunch.java(System.getProperty("java.home"), System.getProperty("os.name", "").startsWith("Windows")),
				options, client, copy(client.getParentFile(), jar, sha), args));
			Process p = process = new ProcessBuilder(command).directory(new File(System.getProperty("user.dir")))
				.redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT).start();
			try (java.io.OutputStream in = p.getOutputStream()) {
				in.write((server.getLocalPort() + " " + word + " " + AcademyHop.currentWorld() + " " + GameShell.frameWidth + " " + GameShell.frameHeight + "\n").getBytes(StandardCharsets.US_ASCII));
			}
			try (Socket s = accept(server, p)) {
				s.setSoTimeout(LOAD_MS);
				DataInputStream from = new DataInputStream(s.getInputStream());
				DataOutputStream to = new DataOutputStream(s.getOutputStream());
				if (!from.readUTF().equals(word) || !from.readBoolean()) {
					throw new IOException("the new client is not ready");
				}
				CompletableFuture<String> given = new CompletableFuture<>();
				AcademyHandover.give(given::complete);
				String game = given.get(15, TimeUnit.SECONDS);
				if (game == null) {
					throw new IOException("the character cannot move now");
				}
				net.runelite.client.RuneLite.saveNow(); // the new client reads the loot and XP so far as the character comes to it
				byte[] text = game.getBytes(StandardCharsets.UTF_8);
				to.writeUTF(new com.google.gson.Gson().toJson(window()));
				to.writeInt(text.length);
				to.write(text);
				to.flush();
				s.setSoTimeout(TAKE_MS);
				took = from.readBoolean();
				if (!took) {
					throw new IOException("the new client did not get into the game");
				}
			}
		} catch (Exception e) {
			System.err.println("update: not taken over, the game goes on as it is: " + e);
		} finally {
			if (!took) {
				cancel();
			}
		}
		return took;
	}

	/** On a Mac: an application like any other from now on, with its Dock icon ([BEHIND]). Java has no call for it; JOGL's window driver makes it as it loads. */
	private static void app() {
		if (MAC) {
			try {
				Class.forName("jogamp.newt.driver.macosx.DisplayDriver");
			} catch (ClassNotFoundException | LinkageError e) {
				System.err.println("update: no Dock icon: " + e);
			}
		}
	}

	/** This client to the front, and the keyboard to the game. */
	private static void front() {
		GameShell.frame.toFront();
		GameShell.canvas.requestFocus();
		if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.APP_REQUEST_FOREGROUND)) {
			java.awt.Desktop.getDesktop().requestForeground(true); // the Mac's: another process's window has the focus
		}
	}

	private static Socket accept(ServerSocket server, Process p) throws IOException {
		server.setSoTimeout(1000);
		for (long until = System.currentTimeMillis() + LOAD_MS; System.currentTimeMillis() < until && p.isAlive(); ) {
			try {
				return server.accept();
			} catch (java.net.SocketTimeoutException e) {
				// asked again while it loads
			}
		}
		throw new IOException("the new client did not start");
	}

	static synchronized void started() {
		running = true;
		tries++;
	}

	/** A try came to nothing; whether it was the last. */
	static synchronized boolean ended(long now) {
		running = false;
		process = null;
		nextAt = now + AGAIN_MS;
		return tries >= TRIES;
	}

	/** The new client is ended: it failed, or the player logged out and the update starts the ordinary way. */
	static void cancel() {
		Process p = process;
		if (p != null) {
			p.destroyForcibly();
		}
	}

	private static AcademyRelaunch.Handoff window() throws Exception {
		AcademyRelaunch.Handoff h = new AcademyRelaunch.Handoff();
		java.awt.EventQueue.invokeAndWait(() -> {
			AcademyRelaunch.window(h);
			h.front = GameShell.frame.isActive();
			h.iconified = (GameShell.frame.getExtendedState() & Frame.ICONIFIED) != 0;
		});
		return h;
	}

	/** [jar] as a file of its own in [dir], written whole; one that another client of this folder wrote already is used as it is when it is the same. */
	static File copy(File dir, byte[] jar, String sha) throws IOException {
		File f = new File(dir, COPY + sha.substring(0, 12) + ".jar");
		if (f.isFile() && AcademyUpdate.sha256(f).equalsIgnoreCase(sha)) {
			return f;
		}
		File part = new File(f.getPath() + ".part");
		Files.write(part.toPath(), jar);
		Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		return f;
	}

	/** The copies older than a day go, but not [mine]. */
	static void clean(File dir, File mine, long now) {
		File[] old = dir.listFiles((d, n) -> n.startsWith(COPY));
		for (File f : old == null ? new File[0] : old) {
			if (!f.equals(mine) && now - f.lastModified() > 24 * 3600_000L) {
				f.delete();
			}
		}
	}

	/** The command for the second client: this one's, from [copy], told which jar it stands for. */
	static List<String> command(String java, List<String> options, File client, File copy, String[] args) {
		List<String> o = new ArrayList<>(options);
		o.add("-D" + CHILD + "=true");
		o.add("-D" + JAR + "=" + client.getPath());
		return AcademyRelaunch.command(java, o, copy, args);
	}

	/** Of a JVM's options, those the player's client was started with: not the ones [command] added. */
	static List<String> own(List<String> options) {
		List<String> o = new ArrayList<>(options);
		o.removeIf(s -> s.startsWith("-D" + CHILD + "=") || s.startsWith("-D" + JAR + "=") || s.equals(BEHIND));
		return o;
	}

	// ---- the new client

	private static volatile Socket parent; // the client in the game; null: this one was started by hand, or has taken over
	private static DataOutputStream tell;
	private static int world, width, height; // the game's picture: the window without its borders and the side panel
	private static AcademyRelaunch.Handoff place;
	private static int away; // the hidden window's x
	private static boolean moved;
	private static boolean asked, shows; // on the client's thread: the character was asked for; this window goes to its place
	private static volatile CompletableFuture<Void> fresh; // done once HD has drawn the game whole after its start anew; null: not waited for
	private static volatile int before; // AcademyHd.starts() as [fresh] was set
	private static int whole; // frames in a row, on the client's thread

	/** The jar this client is, for its updates: client.jar when it runs from a copy. */
	static File jar(File self) {
		String s = System.getProperty(JAR);
		return s == null ? self : new File(s);
	}

	/** Started to take over, and not yet in the other one's place. */
	static boolean waits() {
		return parent != null;
	}

	/** First thing in main: what the client in the game wrote to this one's standard input. */
	static void begin() {
		if (!Boolean.getBoolean(CHILD)) {
			return;
		}
		try {
			String[] f = new java.io.BufferedReader(new java.io.InputStreamReader(System.in, StandardCharsets.US_ASCII)).readLine().split(" ");
			Socket s = new Socket();
			s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), Integer.parseInt(f[0])), 5000);
			tell = new DataOutputStream(s.getOutputStream());
			tell.writeUTF(f[1]);
			world = Integer.parseInt(f[2]);
			width = Integer.parseInt(f[3]);
			height = Integer.parseInt(f[4]);
			parent = s;
		} catch (IOException | RuntimeException e) {
			System.err.println("update: nothing to take over from: " + e);
			System.exit(1);
		}
		AcademyRejoin.pageCovers = true; // no title music under the other one's game
		AcademyHandover.whenReady(() -> {
			if (world != AcademyHop.currentWorld() && AcademyHop.hop(world) != null) {
				end();
				return;
			}
			AcademyHandover.whenReady(() -> {
				Thread t = new Thread(AcademyTakeover::ask, "academy-takeover");
				t.setDaemon(true);
				t.start();
			});
		});
		Thread t = new Thread(() -> {
			try {
				Thread.sleep(LOAD_MS + TAKE_MS);
			} catch (InterruptedException e) {
				return;
			}
			if (waits()) {
				end();
			}
		}, "academy-takeover-limit");
		t.setDaemon(true);
		t.start();
	}

	/** Before the first window: off the screens, and never in front. On Linux minimised: a window manager there moves a window back onto the screen. */
	static void hide(Frame f) {
		if (LINUX) {
			f.setExtendedState(Frame.ICONIFIED);
		}
		int left = 0;
		for (java.awt.GraphicsDevice d : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
			left = Math.min(left, d.getDefaultConfiguration().getBounds().x);
		}
		f.setFocusableWindowState(false);
		f.setLocation(away = left - 4000, 0);
		if (MAC) {
			f.addNotify();
			opacity(f, 0);
		}
	}

	/** A Mac moves a window that opens off the screens back onto them, so it is transparent too; Java has that for windows without borders only, the window behind this one for all. */
	private static void opacity(Frame f, float opacity) {
		try {
			java.lang.reflect.Field peer = java.awt.Component.class.getDeclaredField("peer");
			peer.setAccessible(true);
			Object window = peer.get(f);
			java.lang.reflect.Method m = window.getClass().getMethod("setOpacity", float.class);
			m.setAccessible(true);
			m.invoke(window, opacity);
		} catch (ReflectiveOperationException | RuntimeException e) {
			System.err.println("update: the new window can't be hidden: " + e);
		}
	}

	/** The hidden window with the game's picture at the other one's size, whatever its own borders: another size once it stands there would blank the game to lay it out anew. */
	static void size(Frame f) {
		java.awt.Insets in = f.getInsets();
		java.awt.Dimension d = new java.awt.Dimension(width + in.left + in.right + GameShell.sidebarWidth, height + in.top + in.bottom);
		if (!f.getSize().equals(d)) {
			f.setSize(d);
		}
		if (MAC && !moved) {
			moved = true;
			f.setLocation(away, 0);
		}
	}

	private static void ask() {
		try {
			tell.writeBoolean(true);
			DataInputStream from = new DataInputStream(parent.getInputStream());
			place = new com.google.gson.Gson().fromJson(from.readUTF(), AcademyRelaunch.Handoff.class);
			byte[] text = new byte[from.readInt()];
			from.readFully(text);
			String game = new String(text, StandardCharsets.UTF_8);
			AcademyRuneLite.clientThreadLater(() -> {
				AcademyHandover.take(game);
				asked = true;
			});
		} catch (IOException | RuntimeException e) {
			System.err.println("update: not taken over: " + e);
			end();
		}
	}

	/** Every frame, on the client's thread: once the game is drawn whole this window takes the other one's place. */
	static void frame() {
		if (waits() && !shows) {
			size(GameShell.frame); // the side panel opens, and the borders are known, only after the window
		}
		int state = client.gameState;
		CompletableFuture<Void> f = fresh;
		if (f != null) {
			whole = whole(whole, AcademyHd.starts() != before, state == 30 && InterfaceList.topLevelInterface != -1);
			if (whole == WHOLE) {
				fresh = null;
				f.complete(null);
			}
		}
		if (!asked) {
			return;
		}
		if (AcademyRejoin.drawn(state == 30 && InterfaceList.topLevelInterface != -1)) {
			asked = false;
			shows = true;
			AcademyHandover.shown();
			AcademyRejoin.uncoveredByPage();
			Thread t = new Thread(AcademyTakeover::show, "academy-takeover");
			t.setDaemon(true);
			t.start();
		} else if (state == 10 && !AcademyHandover.waits()) {
			asked = false;
			end();
		}
	}

	/** The frames in a row HD has drawn whole since it [started] anew, after one more: the old start's do not count, nor those while the map loads again. */
	static int whole(int frames, boolean started, boolean ready) {
		return started && ready ? frames + 1 : 0;
	}

	/**
	 * On Linux the window was minimised as HD started in it, and what HD draws to such a window may never reach the screen: once it is
	 * restored the game stayed black (an NVIDIA card, KDE on Wayland). So HD starts anew in the window once it is on the screen,
	 * whenever that is; before the other client ends, unless that one was minimised too.
	 */
	private static void anew(Frame f, AcademyRelaunch.Handoff was) throws Exception {
		CompletableFuture<Void> restored = new CompletableFuture<>();
		java.awt.EventQueue.invokeAndWait(() -> {
			f.addWindowListener(new java.awt.event.WindowAdapter() {
				@Override
				public void windowDeiconified(java.awt.event.WindowEvent e) {
					f.removeWindowListener(this);
					restored.complete(null);
					if (was.iconified) {
						again();
					}
				}
			});
			stand(f, was);
		});
		if (was.iconified) {
			return;
		}
		if (!within(restored, RESTORE_MS)) {
			System.err.println("update: the window did not say that it is back on the screen");
		}
		CompletableFuture<Void> drawn = new CompletableFuture<>();
		before = AcademyHd.starts();
		fresh = drawn;
		again();
		if (!within(drawn, ANEW_MS)) {
			System.err.println("update: HD did not draw the game anew in time");
		}
	}

	private static boolean within(CompletableFuture<Void> f, int ms) throws Exception {
		try {
			f.get(ms, TimeUnit.MILLISECONDS);
			return true;
		} catch (java.util.concurrent.TimeoutException e) {
			return false;
		}
	}

	/** HD anew, a moment after the window is back: the window manager says so before the window is on the screen. */
	private static void again() {
		javax.swing.Timer t = new javax.swing.Timer(200, e -> {
			System.out.println("update: HD starts anew in the restored window");
			AcademyHd.lost();
		});
		t.setRepeats(false);
		t.start();
	}

	private static void show() {
		try {
			if (LINUX && GlRenderer.enabled && !AcademyDriver.ENABLED) {
				anew(GameShell.frame, place);
			} else {
				java.awt.EventQueue.invokeAndWait(() -> stand(GameShell.frame, place));
			}
			Thread.sleep(200); // drawn there before the other one goes
			tell.writeBoolean(true);
			parent.setSoTimeout(10_000);
			parent.getInputStream().read(); // until it has ended
		} catch (Exception e) {
			System.err.println("update: the client before this one: " + e);
		}
		try {
			parent.close();
		} catch (IOException e) {
			// it is gone
		}
		parent = null;
		AcademyWindow.watch();
		AcademyUpdate.settle();
	}

	/** [f] where the other client's window [was]; in front only if that one was. */
	private static void stand(Frame f, AcademyRelaunch.Handoff was) {
		if (AcademyDriver.ENABLED) { // a driven test client stays off the display
			return;
		}
		f.setFocusableWindowState(true);
		f.setBounds(new Rectangle(was.x, was.y, was.w + GameShell.sidebarWidth, was.h));
		f.setExtendedState((was.max ? Frame.MAXIMIZED_BOTH : Frame.NORMAL) | (was.iconified ? Frame.ICONIFIED : 0));
		if (MAC) {
			opacity(f, 1);
		}
		if (was.front && !was.iconified) {
			app();
			front();
		} else if (MAC) { // the player turned to something else meanwhile: once they are back
			f.addWindowFocusListener(new java.awt.event.WindowAdapter() {
				@Override
				public void windowGainedFocus(java.awt.event.WindowEvent e) {
					f.removeWindowFocusListener(this);
					app();
				}
			});
		}
	}

	/** This client will not have the game: it says so and ends. */
	private static void end() {
		try {
			tell.writeBoolean(false);
		} catch (IOException e) {
			// the other one sees the connection close
		}
		System.exit(1);
	}
}
