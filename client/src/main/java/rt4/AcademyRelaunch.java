package rt4;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * academy: a client that staged an update (AcademyUpdate) starts it by itself, with nothing for the player to close or open.
 * The classes cannot be changed under a running client (one jar, static state everywhere), and Windows will not
 * replace a jar a running JVM holds open, so the client hands over to a second, windowless JVM and ends ([start]):
 * that one, run from the staged jar ([main]), waits for the client to be gone, keeps the jar it replaces as
 * client.jar.old, moves the staged jar in whole ([swap]) and starts the client again with the java, the options and
 * the arguments it had. A new build that stops at once with an error is started once more (a player who ended it while it
 * loaded looks the same), then taken out again: client.jar.old comes back ([rollback]), the build goes into
 * update-failed.txt with the time and the reason, and the old client starts. It is tried again by itself after a while
 * ([pause]), never given up. A client started while this goes on (a click on the pinned icon in the moment without a
 * window) ends at once ([busy]): the one on its way is the game, and a second would hold the jar.
 * relaunch.json carries what the next client picks up ([Handoff]): the window's place and size, and the character a
 * dropped or refused login was for, which Remember me's token logs back in (AcademyLogin.handleResume). Never the token itself.
 * The Mac app and the Windows folder need nothing new for this: the jar already lives where the game may write.
 * Desktop only: a refreshed page is the browser's update, and its build leaves this class out of its checks
 * (webclient/tools/Backport.java UNPORTED).
 */
public final class AcademyRelaunch {
	static final String HANDOFF = "relaunch.json", FAILED = "update-failed.txt", LOCK = "update.lock";
	/** In the environment of the client a relaunch starts: [busy] is not for it. */
	private static final String OURS = "ACADEMY_RELAUNCH";
	/** From a try that failed to the next one: after the first, the second, and every one from then on. */
	private static final long[] PAUSES = {5 * 60_000L, 60 * 60_000L, 24 * 60 * 60_000L};
	/** The same while the world refuses the build before it: the player cannot play until it is in. */
	private static final long REQUIRED_PAUSE = 60_000L;
	/** How long after its start the new client has no window yet: until then a click on the icon starts no second one. */
	private static final long OPENING_MS = 8_000L;
	/** A handoff older than this was left by a relaunch that never came: the next start is an ordinary one. */
	static final long FRESH_MS = 5 * 60_000L;
	/** How long the new build is watched: one that ends with an error inside it is taken out again. */
	private static final long WATCH_MS = 20_000L;
	/** How long a move waits on a file that will not give way: Windows lets go of a jar a moment after its JVM has ended. */
	static long patienceMs = 10_000L;
	static boolean windows = System.getProperty("os.name", "").startsWith("Windows");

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
		String bin = java(System.getProperty("java.home"), windows);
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
		ProcessBuilder b = new ProcessBuilder(command).directory(new File(System.getProperty("user.dir"))).inheritIO();
		b.environment().put(OURS, "1");
		return b.start();
	}

	/** [command] to be run in [home], as a player's own click would: not as a client a relaunch starts. */
	static ProcessBuilder from(File home, List<String> command) {
		ProcessBuilder b = new ProcessBuilder(command).directory(home).inheritIO();
		b.environment().remove(OURS);
		return b;
	}

	/** Whether an update is being moved in beside [dir]'s jar right now, and this client is not the one it starts. */
	static boolean busy(File dir) {
		return System.getenv(OURS) == null && held(dir);
	}

	/** Whether a relaunch holds [dir]'s lock. Its JVM's end, however it ends, lets go of it. */
	static boolean held(File dir) {
		if (!new File(dir, LOCK).isFile()) {
			return false;
		}
		try (FileChannel c = lock(dir, 0)) {
			return c == null;
		} catch (IOException e) {
			return false; // never a reason not to start
		}
	}

	/** [dir]'s lock, held until the channel is closed; null when another holds it for all of [patienceMs]. */
	static FileChannel lock(File dir, long patienceMs) throws IOException {
		FileChannel c = FileChannel.open(new File(dir, LOCK).toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
		long until = System.currentTimeMillis() + patienceMs;
		try {
			while (true) {
				try {
					if (c.tryLock() != null) {
						return c;
					}
				} catch (OverlappingFileLockException e) {
					// held in this very JVM
				}
				if (System.currentTimeMillis() >= until) {
					c.close();
					return null;
				}
				Thread.sleep(50);
			}
		} catch (IOException e) {
			c.close();
			throw e;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			c.close();
			return null;
		}
	}

	/**
	 * Whether another window of this game is open from the same folder on Windows, which then will not let client.jar be
	 * replaced: one run by the same java, the zip's own. Elsewhere an open jar gives way.
	 */
	static boolean crowded() {
		if (!windows) {
			return false;
		}
		File java = new File(System.getProperty("java.home"), "bin\\javaw.exe");
		return AcademyShortcut.bundled(new File(System.getProperty("user.dir")), java) && others(java.getParent(), null);
	}

	/** Whether a process other than this one runs a java of [bin], started after [since] (null: whenever). */
	static boolean others(String bin, java.time.Instant since) {
		long self = ProcessHandle.current().pid();
		try {
			return ProcessHandle.allProcesses().anyMatch(p -> p.pid() != self && p.info().command()
				.map(c -> new File(c).getName().startsWith("java") && bin.equalsIgnoreCase(new File(c).getParent())).orElse(false)
				&& (since == null || p.info().startInstant().map(since::isBefore).orElse(false)));
		} catch (RuntimeException e) {
			return false; // not told: the move itself finds out
		}
	}

	private static FileChannel locked; // this JVM's hold on the lock; null: none

	private static void unlock() {
		if (locked != null) {
			try {
				locked.close();
			} catch (IOException e) {
				// its end lets go
			}
			locked = null;
		}
	}

	/** The JVM between the two clients: <pid of the client that ends> <jar> <staged jar> <the command that starts the client>. */
	public static void main(String[] a) {
		boolean ok = false;
		try {
			locked = lock(new File(a[1]).getParentFile(), windows ? 2_000 : 20_000);
			if (locked == null && windows) { // another window's update is moving in, and starts the game: a second would only hold its jar
				System.out.println("update: another is being moved in");
				System.exit(0);
			}
		} catch (IOException e) {
			System.err.println("update: " + LOCK + ": " + e);
		}
		try {
			ok = apply(Long.parseLong(a[0]), new File(a[1]), new File(a[2]), dock(Arrays.asList(a).subList(3, a.length)), WATCH_MS);
		} catch (Throwable t) {
			System.err.println("update: not applied: " + t);
		}
		System.exit(ok ? 0 : 1);
	}

	/**
	 * Once client [pid] is gone: [staged] in for [jar] and the client started with [again]; whether the new build
	 * stayed up. One that ends with an error within [watchMs], twice, is rolled back and the old client started in its place;
	 * a swap that cannot be done changes nothing and starts the old client too. Either way the build is tried again later ([pause]).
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
			if (windows && others(new File(again.get(0)).getParent(), ProcessHandle.current().info().startInstant().orElse(java.time.Instant.MAX))) {
				// a click on the icon before this one was done: that window is the game now, and takes the update itself
				System.err.println("update: left to the window opened meanwhile: " + e);
				return false;
			}
			System.err.println("update: the new build could not be moved in, the game starts as it was: " + e);
			if (sha != null) {
				fail(dir, sha, "could not be moved in, is another window of the game open? " + e);
			}
			run(again);
			return false;
		}
		System.out.println("update: " + jar.getName() + " is now " + sha.substring(0, 12) + ", the one before it " + jar.getName() + ".old; starting it");
		for (int start = 1; ; start++) {
			int code = watch(run(again), watchMs);
			if (code == 0) {
				break;
			}
			System.err.println("update: the new build ended with " + code + " at once");
			if (start == 2) {
				System.err.println("update: back to the one before it");
				fail(dir, sha, "ended with " + code + " as it started");
				rollback(jar);
				run(again);
				drop(staged);
				return false;
			}
		}
		new File(dir, FAILED).delete(); // whatever failed before, this is newer
		drop(staged);
		return true;
	}

	/** The code [p] ended with inside [watchMs]; 0 when it stayed up. The lock goes once its window has had time to open. */
	private static int watch(Process p, long watchMs) throws InterruptedException {
		long opening = Math.min(OPENING_MS, watchMs);
		if (!p.waitFor(opening, TimeUnit.MILLISECONDS)) {
			unlock();
			if (!p.waitFor(watchMs - opening, TimeUnit.MILLISECONDS)) {
				return 0;
			}
		}
		return p.exitValue();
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

	/**
	 * [sha] did not start here, for [why]: a line of its own in update-failed.txt in [dir], which is all a client from
	 * before [pause] reads (it takes the build no more), and one with the time and the reason.
	 */
	static void fail(File dir, String sha, String why) {
		fail(dir, sha, why, System.currentTimeMillis());
	}

	static void fail(File dir, String sha, String why, long now) {
		File f = new File(dir, FAILED);
		try {
			StringBuilder b = new StringBuilder();
			if (lines(dir).stream().noneMatch(sha::equalsIgnoreCase)) {
				b.append(sha).append('\n');
			}
			b.append("# ").append(sha).append(' ').append(now).append(' ').append(java.time.Instant.ofEpochMilli(now)).append(' ')
				.append(line(why)).append('\n');
			if (f.length() > 1 << 15) { // years of tries
				Files.delete(f.toPath());
				b.insert(0, sha + "\n");
			}
			Files.write(f.toPath(), b.toString().getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException e) {
			System.err.println("update: " + FAILED + ": " + e);
		}
	}

	private static String line(String why) {
		return why.replaceAll("\\s+", " ").trim();
	}

	private static List<String> lines(File dir) {
		File f = new File(dir, FAILED);
		if (!f.isFile()) {
			return new ArrayList<>();
		}
		try {
			List<String> l = new ArrayList<>();
			for (String line : new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")) {
				l.add(line.trim());
			}
			return l;
		} catch (IOException e) {
			System.err.println("update: " + FAILED + ": " + e);
			return new ArrayList<>();
		}
	}

	/**
	 * How long until [sha] is tried again in [dir]: 0 when it never failed here or has waited long enough. Never for
	 * good: what stopped it (another window, a game ended while it loaded, a full disk) is mostly gone the next time.
	 * A bare sha256 is from a client before this one, its time the file's.
	 */
	static long pause(File dir, String sha, boolean required, long now) {
		int tries = 0;
		long last = 0;
		boolean bare = false;
		for (String line : lines(dir)) {
			String[] w = line.split(" ");
			if (line.equalsIgnoreCase(sha)) {
				bare = true;
			} else if (w.length > 2 && w[0].equals("#") && w[1].equalsIgnoreCase(sha) && w[2].matches("\\d{1,18}")) {
				tries++;
				last = Math.max(last, Long.parseLong(w[2]));
			}
		}
		if (tries == 0) {
			if (!bare) {
				return 0;
			}
			tries = 1;
			last = new File(dir, FAILED).lastModified();
		}
		long wait = PAUSES[Math.min(tries, PAUSES.length) - 1];
		if (required) {
			wait = Math.min(wait, REQUIRED_PAUSE);
		}
		return now < last ? 0 : Math.max(0, last + wait - now); // a clock set back holds nothing up
	}

	private AcademyRelaunch() {
	}
}
