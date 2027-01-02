package rt4;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * academy: on Windows the game lives in one place of its own, %LOCALAPPDATA%\[brand]\Game, whatever folder it was
 * unzipped to (the Linux launcher does the same in ~/.local/share). A client started anywhere else copies itself there
 * ([put]), starts that one and ends, so the download can be deleted, a second download is no second game, and the
 * Start menu entry and the pin, which the installed client writes (AcademyShortcut), lead to a folder nobody tidies up.
 * The folder it came from is left exactly as it is, but for its settings and history, which are read into the ones in
 * %LOCALAPPDATA%\[brand] first, as they always are (SettingsFile, AcademyAccounts). The installed game keeps itself up to
 * date; a newer download takes its place, an older one only starts it. Whatever fails, the game plays on from where it
 * was started, as it did before this.
 */
final class AcademyInstall {
	static final String GAME = "Game", DONE = "installed.txt", FAILED = "install-failed.txt";
	/** What the game is made of (client/justfile friends-zips). Nothing else in the folder is touched: it may be the Desktop. */
	private static final String[] PARTS = {"runtime", "sprites", "title", "client.jar", "client.jar.sig", "config.json", "README.txt"};
	/** An installed client that ends with an error this soon did not start: the game goes on from here. */
	private static final long WATCH_MS = 8_000L;

	/** A try that failed is not made again at every start: the game plays from its folder meanwhile. */
	private static final long PAUSE_MS = 24 * 60 * 60_000L;

	private AcademyInstall() {
	}

	/** In main, before the updater and the window. Comes back when this client is the one to play; else the installed one runs and this JVM ends. */
	static void start(String[] args) {
		if (!AcademyRelaunch.windows || !GlobalJsonConfig.updateCheck() || AcademyDriver.ENABLED || AcademyTakeover.waits()) {
			return;
		}
		String local = System.getenv("LOCALAPPDATA");
		File here = new File(System.getProperty("user.dir")), java = new File(System.getProperty("java.home"), "bin/javaw.exe");
		if (local == null || local.isEmpty() || !AcademyShortcut.bundled(here, java)) {
			return;
		}
		if (moved(here, new File(new File(local, GlobalJsonConfig.brand()), GAME), AcademyUpdate.stamp, args)) {
			System.exit(0);
		}
	}

	/** Whether the game in [home] runs now, or is about to, in the place of this client, build [stamp] in [here]. */
	static boolean moved(File here, File home, long stamp, String[] args) {
		java.awt.Window says = null;
		File failed = new File(home.getParentFile(), FAILED);
		try {
			if (same(here, home)) {
				failed.delete();
				return false;
			}
			if (Math.abs(System.currentTimeMillis() - failed.lastModified()) < PAUSE_MS) {
				return false;
			}
			home.getParentFile().mkdirs();
			try (FileChannel lock = AcademyRelaunch.lock(home.getParentFile(), 0)) {
				if (lock == null) { // another start is at it, and opens the game
					System.out.println("install: under way already");
					return true;
				}
				net.runelite.client.config.SettingsFile.bring("academy-settings.json", "menu-swaps.txt");
				AcademyAccounts.dir();
				if (stamp(home) < stamp) {
					says = say("Setting up " + GlobalJsonConfig.brand() + "...");
					put(here, home);
					System.out.println("install: the game is in " + home);
				}
				if (stamp(home) < 0) {
					throw new IOException("no game in " + home);
				}
				for (String name : new String[]{AcademyRelaunch.HANDOFF, "academy-window.json"}) { // an update's: the window's place, a login to pick up; and where the last game left the window
					File f = new File(here, name), to = new File(home, name);
					if (f.isFile() && (name.equals(AcademyRelaunch.HANDOFF) || !to.exists())) {
						Files.copy(f.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
					}
				}
				Process p = run(home, args);
				boolean ended = p.waitFor(WATCH_MS / 2, TimeUnit.MILLISECONDS); // its window is there by then
				if (says != null) {
					says.dispose();
				}
				if ((ended || p.waitFor(WATCH_MS / 2, TimeUnit.MILLISECONDS)) && p.exitValue() != 0) { // one that ends well has found another at it
					throw new IOException("the game in " + home + " ended with " + p.exitValue() + " at once");
				}
				new File(here, AcademyRelaunch.HANDOFF).delete();
				return true;
			}
		} catch (Exception e) {
			System.err.println("install: played from " + here + ": " + e);
			try {
				Files.write(failed.toPath(), (new java.util.Date() + " " + here + ": " + e + "\n").getBytes(StandardCharsets.UTF_8));
			} catch (IOException x) {
				System.err.println("install: " + failed + " not written: " + x);
			}
			if (says != null) {
				says.dispose();
			}
			return false;
		}
	}

	static boolean same(File a, File b) throws IOException {
		return b.isDirectory() && Files.isSameFile(a.toPath(), b.toPath());
	}

	/** The build stamp of the game in [home]; -1 when there is none that can be played. */
	static long stamp(File home) {
		if (!new File(home, DONE).isFile() || !AcademyShortcut.bundled(home, new File(home, "runtime/bin/javaw.exe"))) {
			return -1;
		}
		try (ZipFile z = new ZipFile(new File(home, "client.jar"))) {
			ZipEntry e = z.getEntry("academy-stamp.txt");
			if (e == null) {
				return 0;
			}
			try (InputStream in = z.getInputStream(e)) {
				return Long.parseLong(new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim());
			}
		} catch (IOException | NumberFormatException e) {
			return -1;
		}
	}

	/**
	 * The game in [from] as [home], whole or not at all: copied beside it, every file read back, and only then moved
	 * into place. One that is there and cannot give way (it is being played) stays when it can be played.
	 */
	static void put(File from, File home) throws IOException {
		File fresh = new File(home.getPath() + ".new"), was = new File(home.getPath() + ".old");
		delete(fresh);
		delete(was);
		if (!fresh.mkdirs()) {
			throw new IOException("no folder " + fresh);
		}
		try {
			for (String part : PARTS) {
				File f = new File(from, part);
				if (f.exists()) {
					copy(f, new File(fresh, part));
				}
			}
			File bat = new File(from, AcademyShortcut.fileName(GlobalJsonConfig.brand()) + ".bat");
			if (bat.isFile()) {
				copy(bat, new File(fresh, bat.getName()));
			}
			Files.write(new File(fresh, DONE).toPath(), (from + "\n").getBytes(StandardCharsets.UTF_8));
			if (stamp(fresh) < 0) {
				throw new IOException("the copy of " + from + " is not whole");
			}
			if (home.exists()) {
				try {
					move(home, was);
				} catch (IOException e) {
					if (stamp(home) < 0) {
						throw e;
					}
					System.err.println("install: " + home + " is in use and stays as it is: " + e);
					return;
				}
			}
			try {
				move(fresh, home);
			} catch (IOException e) {
				if (was.exists()) {
					move(was, home);
				}
				throw e;
			}
		} finally {
			delete(fresh);
			if (home.exists()) {
				delete(was);
			}
		}
	}

	/** A folder renamed; a virus scanner may hold a new one for a moment. */
	private static void move(File from, File to) throws IOException {
		for (int tries = 0; ; tries++) {
			try {
				Files.move(from.toPath(), to.toPath());
				return;
			} catch (IOException e) {
				if (tries == 20) {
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

	/** [from] and all in it as [to], each file compared with what was read; a saved login a game left in title/ is not the game's. */
	private static void copy(File from, File to) throws IOException {
		Path a = from.toPath(), b = to.toPath();
		Files.walkFileTree(a, new SimpleFileVisitor<Path>() {
			@Override
			public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes x) throws IOException {
				Files.createDirectories(b.resolve(a.relativize(d).toString()));
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path f, BasicFileAttributes x) throws IOException {
				String name = f.getFileName().toString();
				if (name.equals("accounts.json") || name.equals("last-login.json")) {
					return FileVisitResult.CONTINUE;
				}
				Path t = f.equals(a) ? b : b.resolve(a.relativize(f).toString());
				byte[] bytes = Files.readAllBytes(f);
				Files.write(t, bytes);
				if (!java.util.Arrays.equals(bytes, Files.readAllBytes(t))) {
					throw new IOException("the copy of " + f + " is not it");
				}
				return FileVisitResult.CONTINUE;
			}
		});
	}

	/** [dir] gone as far as it lets itself: what is left is tried again the next time. Links are not followed. */
	static void delete(File dir) {
		if (!Files.exists(dir.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
			return;
		}
		try {
			Files.walkFileTree(dir.toPath(), new SimpleFileVisitor<Path>() {
				@Override
				public FileVisitResult visitFile(Path f, BasicFileAttributes x) {
					f.toFile().delete();
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult postVisitDirectory(Path d, IOException e) {
					d.toFile().delete();
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (IOException e) {
			System.err.println("install: " + dir + " is not gone: " + e);
		}
	}

	/** Starts the game in [home] with its own java, as this one was started. */
	private static Process run(File home, String[] args) throws IOException {
		return AcademyRelaunch.from(home, AcademyRelaunch.command(new File(home, "runtime/bin/javaw.exe").getPath(), AcademyRelaunch.options(), new File("client.jar"), args)).start();
	}

	/** A small window that says what takes these seconds: without it a player clicks again. */
	private static java.awt.Window say(String text) {
		try {
			java.awt.Frame f = new java.awt.Frame(GlobalJsonConfig.brand()) {
				@Override
				public void paint(java.awt.Graphics g) {
					g.setColor(new java.awt.Color(0x2b2620));
					g.fillRect(0, 0, getWidth(), getHeight());
					g.setColor(new java.awt.Color(0xffcf3f));
					g.setFont(new java.awt.Font("Dialog", java.awt.Font.BOLD, 16));
					g.drawString(text, (getWidth() - g.getFontMetrics().stringWidth(text)) / 2, getHeight() / 2 + 6);
				}
			};
			f.setUndecorated(true);
			f.setSize(360, 90);
			f.setLocationRelativeTo(null);
			f.setVisible(true);
			return f;
		} catch (RuntimeException | Error e) { // never a reason not to play
			return null;
		}
	}
}
