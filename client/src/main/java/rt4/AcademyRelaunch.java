package rt4;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * academy: a client that staged an update (AcademyUpdate) starts it by itself, with nothing for the player to close or open.
 * The classes cannot be changed under a running client (one jar, static state everywhere), and Windows will not
 * replace a jar a running JVM holds open, so the client hands over to a second, windowless JVM and ends ([start]):
 * that one, run from the staged jar ([main]), waits for the client to be gone, keeps the jar it replaces as
 * client.jar.old, moves the staged jar in whole ([swap]) and starts the client again with the java, the options and
 * the arguments it had. A new build that stops at once with an error is taken out again: client.jar.old comes back
 * ([rollback]), the build's sha256 goes into update-failed.txt (AcademyUpdate stages it no more) and the old client starts.
 * relaunch.json carries what the next client picks up ([Handoff]): the window's place and size, and the character a
 * dropped or refused login was for, which Remember me's token logs back in (AcademyLogin.handleResume). Never the token itself.
 * The Mac app and the Windows folder need nothing new for this: the jar already lives where the game may write.
 * Desktop only: a refreshed page is the browser's update, and its build leaves this class out of its checks
 * (webclient/tools/Backport.java UNPORTED).
 */
public final class AcademyRelaunch {
	static final String HANDOFF = "relaunch.json", FAILED = "update-failed.txt";
	/** A handoff older than this was left by a relaunch that never came: the next start is an ordinary one. */
	static final long FRESH_MS = 5 * 60_000L;
	/** How long the new build is watched: one that ends with an error inside it is taken out again. */
	private static final long WATCH_MS = 20_000L;
	/** How long a move waits on a file that will not give way: Windows lets go of a jar a moment after its JVM has ended. */
	static long patienceMs = 10_000L;

	/** What the client that ends leaves for the one that starts. */
	public static final class Handoff {
		public int x, y, w, h; // the window's place and its size without the side panel; w 0: none known
		public boolean max; // maximised
		public String account, character; // the login to pick up; null: none (the title screen)
		public int world;
		boolean front, iconified; // AcademyTakeover: the window had the focus, was minimised
		long at;

		public boolean resumes() {
			return account != null && character != null;
		}
	}

	/** The game window's place and size into [h]: its width without the side panel, which adds its own again as it opens (ClientUI.resized). */
	static void window(Handoff h) {
		java.awt.Frame f = GameShell.frame;
		if (f == null) {
			return;
		}
		java.awt.Rectangle b = f.getBounds();
		h.x = b.x;
		h.y = b.y;
		h.w = b.width - GameShell.sidebarWidth;
		h.h = b.height;
		h.max = (f.getExtendedState() & java.awt.Frame.MAXIMIZED_BOTH) == java.awt.Frame.MAXIMIZED_BOTH;
	}

	/** The game window put where [was] says the client before this one stood (a driven test client keeps its place off the display); false when it says nothing. */
	public static boolean place(Handoff was) {
		if (was.w <= 0 || was.h <= 0) {
			return false;
		}
		if (AcademyDriver.ENABLED) {
			GameShell.frame.setSize(was.w, was.h);
		} else {
			GameShell.frame.setBounds(was.x, was.y, was.w, was.h);
		}
		if (was.max) {
			GameShell.frame.setExtendedState(java.awt.Frame.MAXIMIZED_BOTH);
		}
		return true;
	}

	/** [h] beside the jar in [dir], written whole. */
	static void leave(File dir, Handoff h, long now) throws IOException {
		h.at = now;
		File part = new File(dir, HANDOFF + ".part");
		Files.write(part.toPath(), new com.google.gson.Gson().toJson(h).getBytes(StandardCharsets.UTF_8));
		move(part, new File(dir, HANDOFF), 0);
	}

	/** The handoff in [dir], taken once (the file goes); null with none, a stale one or one that does not read. */
	static Handoff take(File dir, long now) {
		File f = new File(dir, HANDOFF);
		if (!f.isFile()) {
			return null;
		}
		try {
			Handoff h = new com.google.gson.Gson().fromJson(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8), Handoff.class);
			return h == null || now - h.at > FRESH_MS || now < h.at ? null : h;
		} catch (IOException | RuntimeException e) {
			return null;
		} finally {
			f.delete();
		}
	}

	/** The JVM's own launcher under [javaHome]; on Windows the one without a console window. */
	static String java(String javaHome, boolean windows) {
		return new File(javaHome, windows ? "bin/javaw.exe" : "bin/java").getPath();
	}

	/** The options this client was started with. */
	static List<String> options() {
		return AcademyTakeover.own(java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments());
	}

	/** The command that starts this client again as it was started: the same java, its options, the jar, main's arguments. */
	static List<String> command(String java, List<String> jvmArgs, File jar, String[] args) {
		List<String> c = new ArrayList<>();
		c.add(java);
		c.addAll(jvmArgs);
		c.add("-jar");
		c.add(jar.getPath());
		c.addAll(Arrays.asList(args));
		return c;
	}

	/** [command] with the Mac app's own name and icon in the Dock, when its java is inside one: a running java does not say it was given them, and without them it stands there as Java. */
	static List<String> dock(List<String> command) {
		File app = new File(command.get(0));
		while (app != null && !app.getName().endsWith(".app")) {
			app = app.getParentFile();
		}
		File icon = new File(app, "Contents/Resources/AppIcon.icns");
		if (app == null || !icon.isFile() || command.stream().anyMatch(s -> s.startsWith("-Xdock:"))) {
			return command;
		}
		List<String> c = new ArrayList<>(command);
		c.addAll(1, Arrays.asList("-Xdock:name=" + app.getName().replace(".app", ""), "-Xdock:icon=" + icon.getPath()));
		return c;
	}

	/** The command for the JVM between the two clients: [main], from the staged jar, told this client's pid and how to start it again. */
	static List<String> helper(String java, long pid, File jar, File staged, List<String> again) {
		List<String> c = new ArrayList<>(Arrays.asList(java, "-Djava.awt.headless=true", "-cp", staged.getPath(), AcademyRelaunch.class.getName(),
			String.valueOf(pid), jar.getPath(), staged.getPath()));
		c.addAll(again);
		return c;
	}

	/**
	 * In the client that ends: leaves [h] and starts the JVM that swaps [staged] in for [jar] and starts the client
	 * again with main's [args]. The caller has checked the staged jar's signature and exits once this returns; an
	 * exception means nothing was started and it plays on.
	 */
	static void start(File jar, File staged, Handoff h, String[] args) throws IOException {
		try {
			leave(jar.getParentFile(), h, System.currentTimeMillis());
		} catch (IOException e) {
			System.err.println("update: no " + HANDOFF + " (the window opens where a first start puts it): " + e);
		}
		String bin = java(System.getProperty("java.home"), System.getProperty("os.name", "").startsWith("Windows"));
		List<String> again = command(bin, options(), jar, args);
		try {
			run(helper(bin, ProcessHandle.current().pid(), jar, staged, again));
		} catch (IOException | RuntimeException e) {
			new File(jar.getParentFile(), HANDOFF).delete(); // nothing takes over: the next start is an ordinary one
			throw e;
		}
	}

	private static Process run(List<String> command) throws IOException {
		// the same folder and the same output (the Mac launcher's client.log) as the client that started it
		return new ProcessBuilder(command).directory(new File(System.getProperty("user.dir"))).inheritIO().start();
	}

	/** The JVM between the two clients: <pid of the client that ends> <jar> <staged jar> <the command that starts the client>. */
	public static void main(String[] a) {
		boolean ok = false;
		try {
			ok = apply(Long.parseLong(a[0]), new File(a[1]), new File(a[2]), dock(Arrays.asList(a).subList(3, a.length)), WATCH_MS);
		} catch (Throwable t) {
			System.err.println("update: not applied: " + t);
		}
		System.exit(ok ? 0 : 1);
	}

	/**
	 * Once client [pid] is gone: [staged] in for [jar] and the client started with [again]; whether the new build
	 * stayed up. One that ends with an error within [watchMs] is rolled back and the old client started in its place;
	 * a swap that cannot be done changes nothing and starts the old client too. Either way the build is not tried again.
	 */
	static boolean apply(long pid, File jar, File staged, List<String> again, long watchMs) throws Exception {
		ProcessHandle old = ProcessHandle.of(pid).orElse(null);
		if (old != null) {
			try {
				old.onExit().get(30, TimeUnit.SECONDS);
			} catch (java.util.concurrent.TimeoutException e) {
				System.err.println("update: the client did not end: nothing changed");
				return false;
			}
		}
		File dir = jar.getParentFile();
		String sha = null;
		try {
			sha = AcademyUpdate.sha256(staged);
			swap(jar, staged);
		} catch (IOException e) {
			System.err.println("update: the new build could not be moved in, the game starts as it was: " + e);
			if (sha != null) {
				fail(dir, sha);
			}
			run(again);
			return false;
		}
		System.out.println("update: " + jar.getName() + " is now " + sha.substring(0, 12) + ", the one before it " + jar.getName() + ".old; starting it");
		Process p = run(again);
		if (p.waitFor(watchMs, TimeUnit.MILLISECONDS) && p.exitValue() != 0) {
			System.err.println("update: the new build ended with " + p.exitValue() + " at once: back to the one before it");
			fail(dir, sha);
			rollback(jar);
			run(again);
			drop(staged);
			return false;
		}
		drop(staged);
		return true;
	}

	private static File sig(File jar) {
		return new File(jar.getPath() + ".sig");
	}

	private static File old(File jar) {
		return new File(jar.getPath() + ".old");
	}

	/**
	 * [staged] becomes [jar], and the jar it replaces stays as <jar>.old. Each file is written whole under another name
	 * and moved in, so a stop at any point leaves a whole jar under every name; the signatures the Mac launcher checks
	 * before it runs a jar (client.jar.sig) go with their jars.
	 */
	static void swap(File jar, File staged) throws IOException {
		put(jar, old(jar));
		put(sig(jar), sig(old(jar)));
		File part = new File(jar.getPath() + ".part");
		Files.copy(staged.toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING);
		if (!AcademyUpdate.sha256(part).equals(AcademyUpdate.sha256(staged))) {
			Files.deleteIfExists(part.toPath());
			throw new IOException("the copy of " + staged.getName() + " is not it");
		}
		move(part, jar, patienceMs);
		put(sig(staged), sig(jar));
	}

	/** <jar>.old back as [jar], with its signature. */
	static void rollback(File jar) throws IOException {
		if (!old(jar).isFile()) {
			throw new IOException("no " + old(jar).getName() + " to go back to");
		}
		put(old(jar), jar);
		put(sig(old(jar)), sig(jar));
	}

	/** A copy of [from] as [to], moved in whole; no [from]: no [to] either (a jar without a signature). */
	private static void put(File from, File to) throws IOException {
		if (!from.isFile()) {
			Files.deleteIfExists(to.toPath());
			return;
		}
		File part = new File(to.getPath() + ".part");
		Files.copy(from.toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING);
		move(part, to, patienceMs);
	}

	private static void move(File part, File to, long patienceMs) throws IOException {
		long until = System.currentTimeMillis() + patienceMs;
		while (true) {
			try {
				Files.move(part.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				return;
			} catch (IOException e) {
				if (System.currentTimeMillis() >= until) {
					Files.deleteIfExists(part.toPath());
					throw e;
				}
				try {
					Thread.sleep(250);
				} catch (InterruptedException i) {
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}
	}

	/** The staged jar and its signature go once they are in (on Windows not while this JVM runs from it: the client drops it later, AcademyUpdate.check). */
	static void drop(File staged) {
		sig(staged).delete();
		staged.delete();
	}

	/** [sha] joins the builds that did not start here (update-failed.txt in [dir]). */
	static void fail(File dir, String sha) {
		try {
			Files.write(new File(dir, FAILED).toPath(), (sha + "\n").getBytes(StandardCharsets.US_ASCII), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException e) {
			System.err.println("update: " + FAILED + ": " + e);
		}
	}

	/** The sha256 of every build that did not start from [dir]. */
	static Set<String> failed(File dir) {
		Set<String> s = new LinkedHashSet<>();
		File f = new File(dir, FAILED);
		if (f.isFile() && f.length() < 1 << 16) {
			try {
				for (String line : Files.readAllLines(f.toPath(), StandardCharsets.US_ASCII)) {
					if (!line.trim().isEmpty()) {
						s.add(line.trim().toLowerCase(java.util.Locale.ROOT));
					}
				}
			} catch (IOException e) {
				System.err.println("update: " + FAILED + ": " + e);
			}
		}
		return s;
	}

	private AcademyRelaunch() {
	}
}
