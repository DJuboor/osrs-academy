package rt4;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * academy: a player's client keeps itself current (config.json update_check; off unless set, so a developer's install
 * never does this). At launch, on reaching the title screen, when the world starts its update timer and every ten minutes it
 * asks whether its own jar is the shipped one (the jar's build, sha256 and the newest ship's line): the files a public
 * host serves from its disk apart from the worlds (update_url: version.json and <build>/client.jar, so a ship's
 * downloads are not a world's to send), and the world itself (orb_url's /api/client/version and /jar) where there are
 * none or they do not serve ([check]). If not, it downloads the jar beside itself
 * as client.jar.new, kept only when its sha256 is the answer's, its build stamp is newer than this jar's, and its signature
 * (the version's "stamp_sig": SHA256withRSA over "stamp:sha256", made by `just ship` with the key only the shipping
 * machine holds; [newer]) checks against the public half this jar
 * carries (academy-update-key.txt, `just client signing-key`): a world, the files' host, or anyone between them and the
 * player, can offer a jar but cannot make one this client runs. An unsigned or badly signed jar is never staged; a download that fails is
 * tried again with a growing wait ([retryIn]) and the client plays on meanwhile.
 *
 * A staged update starts by itself. In the game a second client takes the character over and this one ends, with no logout
 * (AcademyTakeover). Where that can't be ([decide], [tick]): on the title screen the client hands over
 * to AcademyRelaunch (the jar swapped in whole, the one before it kept, the client started again in the same window's
 * place) and the title screen is back in a few seconds; in the game it says so in chat once and applies at the
 * logout. It waits for the world to answer first: a client started during the world's restart would stop at loading. A session the world dropped (its restart for a ship) or a login the world refused (a required ship, reply 6)
 * is picked up after the relaunch: Remember me's token logs the character back in (AcademyLogin.handleResume). A client closed
 * before it applied finds its client.jar.new at the next start and starts it the same way; the Mac launcher (friends/mac/launcher)
 * moves it in only to check it, and runs it only when it is signed and no older than the app's own jar. The first run after a swap shows What's new (AcademyWhatsNew): the ship lines between the build it replaced
 * (last-build.txt beside the jar) and its own.
 */
public final class AcademyUpdate {
	static final String STAGED = "client.jar.new";
	static final String LAST_BUILD = "last-build.txt";
	private static final long EVERY_MS = 10 * 60_000L;
	/** A dropped session or a refused login is picked up by a relaunch only this soon after it. */
	private static final long RESUME_MS = 10 * 60_000L;

	private static volatile File jar; // client.jar
	private static volatile File running; // the jar this JVM runs: client.jar, or a copy of it (AcademyTakeover)
	private static final Object wake = new Object();
	private static final Object files = new Object(); // the staged jar and its signature change, and are run, as a pair
	private static long asked; // when a check was asked for ahead of the next one due (0: none); under wake
	private static volatile long checkedAt;
	/** The world's answer for the checked jar staged beside this one; null: none. */
	private static volatile Map<?, ?> ready;
	/** The download under way: bytes in, bytes in all (0: none). */
	static volatile long got, size;
	private static volatile boolean required; // the world refused this build at login (a required ship)
	private static volatile String problem; // why the last check staged nothing; null: it went through
	private static volatile boolean stuck; // the problem is one another try will not mend (a jar this client does not take)
	private static volatile boolean applying;
	private static volatile boolean crowded; // another window of the game keeps the jar from being replaced (AcademyRelaunch.crowded)
	private static boolean told; // the chat line for an update that did not go through
	private static volatile String[] resume; // the login to pick up after a relaunch: account, character, world id
	private static volatile long resumeAt;
	private static boolean atTitle;
	// the world's game port, asked before a handover: a client started while the world is away (its restart for the very
	// ship that brought the update) never gets past its loading screen (js5io after four tries), so the update waits here
	private static volatile long upAt; // when it last answered
	private static volatile boolean probing, away;
	private static long probeAt;
	private static String[] mainArgs = new String[0];
	/** What the client this one took over from left (AcademyRelaunch.Handoff): the window's place, a login to pick up; null on an ordinary start. */
	public static volatile AcademyRelaunch.Handoff handoff;
	private static String announced; // the sha256 whose "update is ready" line was posted
	private static final java.util.Queue<String> chat = new java.util.concurrent.ConcurrentLinkedQueue<>();
	private static volatile List<String> whatsNew;
	private static String build;
	/** The key ships are signed with, its public half (academy-update-key.txt); null: this client stages no update. */
	static volatile PublicKey updateKey = loadKey();
	/** This build's stamp, its commit time in seconds (academy-stamp.txt, written by the build); 0 from a build without one. */
	static volatile long stamp = loadStamp();

	static long loadStamp() {
		try (InputStream in = AcademyUpdate.class.getResourceAsStream("/academy-stamp.txt")) {
			return in == null ? 0 : Long.parseLong(new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim());
		} catch (IOException | NumberFormatException e) {
			return 0;
		}
	}


	/** The build this jar was made from (academy-build.txt, written by the build); "" from a build tree without one. */
	public static synchronized String build() {
		if (build == null) {
			try (InputStream in = AcademyUpdate.class.getResourceAsStream("/academy-build.txt")) {
				build = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim();
			} catch (IOException e) {
				build = "";
			}
		}
		return build;
	}

	/** At launch, off the main thread: a world that does not answer never holds up the client. [args]: main's, for the client a relaunch starts. */
	public static void start(String[] args) {
		if (!GlobalJsonConfig.updateCheck()) {
			return;
		}
		mainArgs = args.clone();
		File self; // the jar this JVM runs
		try {
			self = new File(AcademyUpdate.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		} catch (Exception e) {
			return;
		}
		if (!self.isFile()) {
			return; // classes from a build tree, not a jar
		}
		running = self;
		if (!AcademyTakeover.waits() && AcademyRelaunch.busy(AcademyTakeover.jar(self).getParentFile())) {
			System.out.println("update: one is being moved in, and the game opens by itself: this start ends here");
			System.exit(0);
		}
		if (!AcademyTakeover.waits()) { // else once it is in the other client's place ([settle])
			watch();
		}
	}

	/** This client has taken over from the one before it, which has ended: the staged jar it is a copy of moves in, and updates go on from here. */
	static void settle() {
		if (running == null) {
			return;
		}
		File client = AcademyTakeover.jar(running), staged = new File(client.getParentFile(), STAGED);
		synchronized (files) {
			try {
				if (staged.isFile() && sha256(staged).equals(sha256(running))) {
					AcademyRelaunch.swap(client, staged);
					AcademyRelaunch.drop(staged);
				}
			} catch (IOException e) { // it stays staged: the next start moves it in
				System.err.println("update: " + client.getName() + " not replaced yet: " + e);
			}
		}
		watch();
	}

	private static void watch() {
		File self = AcademyTakeover.jar(running);
		checkedAt = System.currentTimeMillis();
		handoff = AcademyRelaunch.take(self.getParentFile(), checkedAt);
		AcademyTakeover.clean(self.getParentFile(), running, checkedAt);
		jar = self;
		Thread t = new Thread(() -> {
			String old = swapped(self.getParentFile(), build());
			if (old != null) {
				try {
					List<String> lines = notes(GlobalJsonConfig.orbUrl(), old, build());
					if (!lines.isEmpty()) {
						whatsNew = lines;
						chat.add("The game has been updated: What's new is at the top of the screen.");
					}
				} catch (Exception e) {
					System.err.println("update: no notes: " + e);
				}
			}
			for (int failures = 0; ; ) {
				failures = checkOnce() ? 0 : failures + 1;
				// a failed check comes again sooner, a quarter either way so a world's clients do not all ask at once
				long wait = failures == 0 ? EVERY_MS : (long) (retryIn(failures, required || resuming()) * (0.75 + Math.random() / 2));
				try {
					synchronized (wake) {
						long due = System.currentTimeMillis() + wait;
						for (long left; (left = (asked != 0 && asked < due ? asked : due) - System.currentTimeMillis()) > 0; ) {
							wake.wait(left);
						}
						asked = 0;
					}
				} catch (InterruptedException e) {
					return;
				}
			}
		}, "academy-update");
		t.setDaemon(true);
		t.start();
	}

	/** A check in [delayMs], ahead of the next one due. */
	private static void soon(long delayMs) {
		if (jar == null) {
			return;
		}
		synchronized (wake) {
			long at = System.currentTimeMillis() + delayMs;
			if (asked == 0 || at < asked) {
				asked = at;
			}
			wake.notifyAll();
		}
	}

	/** A check now (the test driver's `update`). */
	static void checkNow() {
		soon(0);
	}

	/** The wait before the next check after [failures] failed in a row: doubling, from 5 s to a minute when the player is waiting on it ([urgent]), else from 30 s to the ten minutes between checks. */
	static long retryIn(int failures, boolean urgent) {
		long first = urgent ? 5_000L : 30_000L, most = urgent ? 60_000L : EVERY_MS;
		return Math.min(most, first << Math.min(Math.max(failures, 1) - 1, 20));
	}

	/** Whether the check went through (the world answered: its jar is this one, or is staged, or is one this client does not take). */
	private static boolean checkOnce() {
		try {
			Map<?, ?> v = check(GlobalJsonConfig.updateUrl(), GlobalJsonConfig.orbUrl(), jar, required);
			System.out.println("update: " + (v == null ? "this client is the world's" : "build " + v.get("build") + " staged as " + STAGED));
			problem = null;
			stuck = false;
			ready = v;
			if (v != null && !String.valueOf(v.get("sha256")).equals(announced)) {
				announced = String.valueOf(v.get("sha256"));
				if (!AcademyTakeover.can()) { // else it starts by itself, and says so once it runs (What's new)
					chat.add(readyLine(v));
				}
			}
			return true;
		} catch (NotTaken e) {
			System.err.println("update: " + e.getMessage());
			problem = e.getMessage();
			stuck = !(e instanceof Later);
			if (!stuck && !told) {
				told = true;
				chat.add("The last game update didn't finish. It will be tried again by itself.");
			}
			return stuck || !required && !resuming();
		} catch (Exception e) {
			System.err.println("update: not checked: " + e);
			problem = String.valueOf(e);
			stuck = false;
			return false;
		} finally {
			size = 0;
			checkedAt = System.currentTimeMillis();
		}
	}

	/** The chat line for an update staged mid-session. */
	static String readyLine(Map<?, ?> v) {
		Object note = v.get("note");
		return "A client update is ready: " + (note == null ? "build " + v.get("build") : note) + ". It applies when you log out.";
	}

	/** Where the client is, for a staged update. */
	enum Where { BUSY, TITLE, PLAYING }

	/** What a staged update does now. */
	enum Do { WAIT, APPLY, APPLY_AND_RESUME }

	/**
	 * The title screen with no login under way is the one place an update starts. In the game, loading into it or
	 * reconnecting (25, 30, 40) the player is never interrupted; anything else (loading, a login in flight) waits.
	 */
	static Where where(int gameState, boolean loggingIn) {
		if (gameState == 10) {
			return loggingIn ? Where.BUSY : Where.TITLE;
		}
		return gameState == 25 || gameState == 30 || gameState == 40 ? Where.PLAYING : Where.BUSY;
	}

	/**
	 * [staged]: a checked jar waits beside this one. [resume]: the player did not choose to be on the title screen (the
	 * world dropped the session, or refused this build's login), so the relaunch logs the character back in.
	 */
	static Do decide(boolean staged, Where where, boolean resume) {
		if (!staged || where != Where.TITLE) {
			return Do.WAIT;
		}
		return resume ? Do.APPLY_AND_RESUME : Do.APPLY;
	}

	/**
	 * The title screen's line under the login box: the download's progress, the relaunch, or why a required update is
	 * not coming; null when there is nothing to say (an update that failed and is not required is tried again quietly).
	 */
	static String banner(boolean applying, boolean away, boolean crowded, long got, long size, boolean required, String problem, boolean stuck, String site) {
		if (applying) {
			return "Updating: starting the new version...";
		}
		if (away) {
			return "Update ready: waiting for the world to come back...";
		}
		if (crowded) {
			return "Update ready: close the other game windows to install it.";
		}
		if (size > 0) {
			return "Updating: " + Math.min(100, got * 100 / size) + "%";
		}
		if (!required) {
			return null;
		}
		if (problem == null) {
			return "Updating...";
		}
		return stuck ? "Update required, and it could not be installed: download the game again" + (site == null ? "." : " at " + site + "/download")
			: "Update required: it did not go through. Trying again...";
	}

	/** [banner] for this client now. */
	public static String banner() {
		return jar == null ? null : banner(applying, away, crowded, got, size, required, problem, stuck, GlobalJsonConfig.siteUrl());
	}

	private static boolean resuming() {
		return resume != null && System.currentTimeMillis() - resumeAt < RESUME_MS;
	}

	/**
	 * The world refused this build's login for [character] of [account] on [world] (a required ship): the update is
	 * fetched now and the login picked up after the relaunch. The login box's line.
	 */
	public static String refused(String account, String character, int world) {
		if (jar == null) { // a client that does not update itself: the browser's page, a build tree, a developer's install
			return "web".equals(System.getProperty("os.name")) ? "Update required: refresh the page" : "Update required: restart the game";
		}
		required = true;
		if (account != null && character != null) {
			resume = new String[]{account, character, String.valueOf(world)};
			resumeAt = System.currentTimeMillis();
		}
		soon(0);
		return "Update required: updating now.";
	}

	/** The connection dropped under a session, not by a logout (Protocol.handleConnectionLost): if an update is why, the relaunch logs [who] (AcademyLogin.playing) back in. */
	public static void dropped(String[] who) {
		if (jar == null) {
			return;
		}
		if (who != null) {
			resume = who;
			resumeAt = System.currentTimeMillis();
		}
		soon(0);
	}

	/** The world started its update timer (a ship's two minutes): the check comes within the first of them, each client at its own moment. */
	public static void rebooting() {
		soon((long) (Math.random() * 60_000));
	}

	/** Every client loop, on the client's thread: a staged update starts once the client is on the title screen. */
	public static void tick() {
		if (jar == null || applying) {
			return;
		}
		int state = client.gameState;
		if (state == 30) { // in the game on this build: nothing to pick up, nothing required
			resume = null;
			required = false;
		}
		Where w = where(state, LoginManager.step != 0 || AcademyHop.hopping() || AcademyLogin.busy());
		if (w == Where.TITLE && !atTitle && System.currentTimeMillis() - checkedAt > 60_000L) {
			soon(0); // back on the title screen (a logout): the newest build is asked for
		}
		atTitle = w == Where.TITLE;
		if (AcademyTakeover.running()) { // a second client is loading, or has the character; a player who has logged out waits for no other
			if (w == Where.TITLE) {
				AcademyTakeover.cancel();
			}
			return;
		}
		if (ready != null && state == 30 && AcademyTakeover.due(String.valueOf(ready.get("sha256")), System.currentTimeMillis(), Player.rebootTimer) && AcademyTakeover.can() && AcademyTakeover.unseen()) {
			takeOver(ready);
			return;
		}
		String[] who = resuming() ? resume : null;
		Do d = decide(ready != null, w, who != null);
		if (d == Do.WAIT) {
			away = crowded = false;
			return;
		}
		long now = System.currentTimeMillis();
		if (now - upAt < 5_000L) {
			apply(d == Do.APPLY_AND_RESUME ? who : null);
		} else if (!probing && now >= probeAt) {
			probing = true;
			probeAt = now + 3_000L;
			String host = GlobalJsonConfig.instance.ip_management;
			int port = GlobalJsonConfig.instance.server_port + client.worldListId;
			Thread t = new Thread(() -> {
				boolean up = answers(host, port), others = up && AcademyRelaunch.crowded();
				crowded = others;
				if (up && !others) {
					upAt = System.currentTimeMillis();
				}
				away = !up;
				probing = false;
			}, "academy-update-probe");
			t.setDaemon(true);
			t.start();
		}
	}

	/** Whether [host]:[port] takes a connection within three seconds. */
	static boolean answers(String host, int port) {
		try (java.net.Socket s = new java.net.Socket()) {
			s.connect(new java.net.InetSocketAddress(host, port), 3000);
			return true;
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}

	/** A checked update waits beside this jar, or is starting: its relaunch logs back in, so a rejoin waits for it (AcademyRejoin). */
	static boolean staged() {
		return jar != null && (ready != null && !crowded || applying);
	}

	/** The player's own click on the title screen: what they do next is theirs, no login is picked up for them. */
	static void touched() {
		resume = null;
	}

	/** Starts the staged build [v] beside this client, which ends once the new one has the character and shows it; else this one plays on. */
	private static void takeOver(Map<?, ?> v) {
		AcademyTakeover.started();
		String[] who = AcademyLogin.playing();
		Thread t = new Thread(() -> {
			boolean took = false;
			try {
				byte[] bytes;
				synchronized (files) {
					bytes = checked();
				}
				System.out.println("update: starting build " + v.get("build") + " beside this one");
				took = AcademyTakeover.run(jar, bytes, sha256(bytes), mainArgs);
			} catch (Exception e) {
				System.err.println("update: not started, the game goes on as it is: " + e);
			}
			if (took) {
				System.exit(0);
			}
			if (AcademyHandover.lost()) { // the character had moved already: back in as after a dropped connection
				resume = who;
				resumeAt = System.currentTimeMillis();
			}
			if (AcademyTakeover.ended(System.currentTimeMillis())) {
				chat.add(readyLine(v));
			}
		}, "academy-update-takeover");
		t.setDaemon(true);
		t.start();
	}

	/** The staged jar's bytes, their signature checked again as they are run, not only as they came: this folder is the user's to write. */
	private static byte[] checked() throws IOException {
		byte[] bytes = Files.readAllBytes(new File(jar.getParentFile(), STAGED).toPath());
		if (!signed(bytes, new String(Files.readAllBytes(new File(jar.getParentFile(), STAGED + ".sig").toPath()), StandardCharsets.US_ASCII).trim())) {
			throw new IOException(STAGED + " is not the jar the ships' key signed: dropped, the next check fetches it again");
		}
		return bytes;
	}

	/** Hands over to the staged build (AcademyRelaunch) and ends this client; a staged jar that does not check out, or a handover that does not start, is dropped and the client plays on. */
	private static void apply(String[] who) {
		applying = true;
		Map<?, ?> v = ready;
		AcademyRelaunch.Handoff h = new AcademyRelaunch.Handoff();
		AcademyRelaunch.window(h);
		if (who != null) {
			h.account = who[0];
			h.character = who[1];
			h.world = Integer.parseInt(who[2]);
		}
		Thread t = new Thread(() -> {
			File staged = new File(jar.getParentFile(), STAGED), sig = new File(jar.getParentFile(), STAGED + ".sig");
			synchronized (files) {
				boolean checked = false;
				try {
					checked();
					checked = true;
					System.out.println("update: starting build " + v.get("build") + (who == null ? "" : ", then back in as " + who[1]));
					AcademyRelaunch.start(jar, staged, h, mainArgs);
					System.exit(0);
				} catch (Exception e) {
					System.err.println("update: not started, the game goes on as it is: " + e);
					if (checked) { // the jar is the ships', but nothing here starts it: tried again later
						AcademyRelaunch.fail(jar.getParentFile(), String.valueOf(v.get("sha256")).toLowerCase(java.util.Locale.ROOT), "not started: " + e);
					}
					staged.delete();
					sig.delete();
					ready = null;
					problem = String.valueOf(e);
					stuck = false;
					applying = false;
				}
			}
		}, "academy-update-apply");
		t.setDaemon(true);
		t.start();
	}

	/** A jar this client does not take, however often it is offered: not newer, not signed, or one that did not start here ([Later]). */
	static class NotTaken extends IOException {
		NotTaken(String message) {
			super(message);
		}
	}

	/** A build that did not start here, and is tried again in a while (AcademyRelaunch.pause). */
	static final class Later extends NotTaken {
		Later(String message) {
			super(message);
		}
	}

	/** The host said this address asks too often (429): the answer is to wait, not to ask elsewhere. */
	static final class Limited extends IOException {
		Limited(String message) {
			super(message);
		}
	}

	/** Every frame (AcademySettings.draw): in the game, the waiting chat lines, and What's new once. */
	public static void frame() {
		if (client.gameState != 30) {
			return;
		}
		for (String line; (line = chat.poll()) != null; ) {
			Chat.add(JagString.EMPTY, 0, JagString.of(line));
		}
		List<String> lines = whatsNew;
		net.runelite.client.ui.overlay.OverlayManager overlays = lines == null ? null : net.runelite.client.RuneLite.getInstance(net.runelite.client.ui.overlay.OverlayManager.class);
		if (overlays != null) {
			whatsNew = null;
			overlays.add(new AcademyWhatsNew(lines));
		}
	}

	/** The build that ran here last when it is not [build] (an update moved in), else null; [build] is remembered. */
	static String swapped(File dir, String build) {
		if (build.isEmpty()) {
			return null;
		}
		File f = new File(dir, LAST_BUILD);
		String old = null;
		try {
			old = f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim() : null;
			Files.write(f.toPath(), build.getBytes(StandardCharsets.UTF_8));
		} catch (IOException e) {
			System.err.println("update: " + LAST_BUILD + ": " + e);
		}
		return old == null || old.isEmpty() || old.equals(build) ? null : old;
	}

	/** The ship lines between client builds [from] and [to] (the world's /api/client/notes). */
	static List<String> notes(String base, String from, String to) throws IOException {
		String q = "?from=" + java.net.URLEncoder.encode(from, "UTF-8") + "&to=" + java.net.URLEncoder.encode(to, "UTF-8");
		try (java.io.Reader r = new java.io.InputStreamReader(AcademyHttp.capped(get(base + "/api/client/notes" + q)), "UTF-8")) {
			Map<?, ?> m = new com.google.gson.Gson().fromJson(r, Map.class);
			List<String> out = new java.util.ArrayList<>();
			if (m != null && m.get("lines") instanceof List) {
				for (Object o : (List<?>) m.get("lines")) {
					out.add(String.valueOf(o));
				}
			}
			return out;
		}
	}

	/**
	 * The check: of the client's files where they are served apart from the worlds ([files]: update_url; null: nowhere),
	 * and of [world] itself only when there are none, when they do not serve, or when they offer nothing to a client
	 * the world refused ([refused]: the files are behind the world). Not when their host says this address asks too
	 * often ([Limited]): the world is not a way around that wait. Either answer is checked the same way.
	 */
	static Map<?, ?> check(String files, String world, File jar, boolean refused) throws IOException {
		if (files != null) {
			try {
				Map<?, ?> v = stage(files + "/version.json", files + "/{build}/client.jar", jar);
				if (v != null || !refused) {
					return v;
				}
			} catch (Limited e) {
				throw e;
			} catch (NotTaken e) {
				if (!refused) {
					throw e;
				}
			} catch (IOException e) {
				System.err.println("update: " + files + " does not serve, the world is asked: " + e);
			}
		}
		return check(world, jar);
	}

	/** Stages the world's client beside [jar] when [jar] is not it: the world's answer when one is staged, null when [jar] is current. */
	static Map<?, ?> check(String base, File jar) throws IOException {
		return stage(base + "/api/client/version", base + "/api/client/jar", jar);
	}

	/** [check] with the answer at [versionUrl] and the jar at [jarUrl] ({build}: the answer's build). */
	private static Map<?, ?> stage(String versionUrl, String jarUrl, File jar) throws IOException {
		Map<?, ?> v;
		try (java.io.Reader r = new java.io.InputStreamReader(AcademyHttp.capped(get(versionUrl)), "UTF-8")) {
			v = new com.google.gson.Gson().fromJson(r, Map.class);
		}
		String want = v == null ? null : (String) v.get("sha256");
		if (want == null) {
			throw new IOException("the world names no client jar");
		}
		File staged = new File(jar.getParentFile(), STAGED);
		if (want.equalsIgnoreCase(sha256(jar))) {
			if (staged.isFile()) { // this very jar, left by the relaunch that moved it in (Windows keeps it while that JVM runs)
				staged.delete();
				new File(jar.getParentFile(), STAGED + ".sig").delete();
			}
			return null;
		}
		long pause = AcademyRelaunch.pause(jar.getParentFile(), want, required, System.currentTimeMillis());
		if (pause > 0) {
			if (staged.isFile() && want.equalsIgnoreCase(sha256(staged))) { // so no launcher moves it in at the next start
				staged.delete();
				new File(jar.getParentFile(), STAGED + ".sig").delete();
			}
			throw new Later("the world's build did not start here before: tried again in " + (pause / 60_000 + 1) + " min");
		}
		if (!newer(v, want)) {
			throw new NotTaken("the world's jar is not a newer build signed with the ships' key: nothing staged");
		}
		if (staged.isFile() && want.equalsIgnoreCase(sha256(staged)) && signed(Files.readAllBytes(staged.toPath()), v.get("sig"))) {
			return v;
		}
		File part = new File(jar.getParentFile(), STAGED + ".part");
		// at most twice this jar's size, hashed and checked as it streams in: never read back whole
		MessageDigest md = digest();
		Signature sig = verifier();
		got = 0;
		size = v.get("size") instanceof Number ? ((Number) v.get("size")).longValue() : 0; // the title screen's progress (banner)
		try (InputStream in = AcademyHttp.capped(get(jarUrl.replace("{build}", java.net.URLEncoder.encode(String.valueOf(v.get("build")), StandardCharsets.UTF_8))), 2 * jar.length());
		     java.io.OutputStream out = Files.newOutputStream(part.toPath())) {
			byte[] buf = new byte[1 << 16];
			for (int n; (n = in.read(buf)) > 0; ) {
				out.write(buf, 0, n);
				md.update(buf, 0, n);
				got += n;
				if (sig != null) {
					sig.update(buf, 0, n);
				}
			}
		} catch (IOException | java.security.SignatureException e) {
			Files.deleteIfExists(part.toPath());
			throw e instanceof IOException ? (IOException) e : new IOException(e);
		}
		if (!want.equalsIgnoreCase(hex(md.digest()))) {
			Files.deleteIfExists(part.toPath());
			throw new IOException("the download's sha256 is not the world's: nothing staged");
		}
		if (!verified(sig, v.get("sig"))) {
			Files.deleteIfExists(part.toPath());
			throw new NotTaken("the download is not signed with the ships' key: nothing staged");
		}
		// its signature beside it, for the Mac launcher, and this client's own handover, to check again before the jar is run
		synchronized (files) {
			Files.write(new File(jar.getParentFile(), STAGED + ".sig").toPath(), ((String) v.get("sig")).getBytes(StandardCharsets.US_ASCII));
			Files.move(part.toPath(), staged.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		}
		return v;
	}

	/**
	 * Whether the world's answer names a build newer than this one (its "stamp", the build's commit time, over [stamp])
	 * whose "stamp_sig" is the ships' key's signature over "stamp:sha256": a world can't serve an older signed jar
	 * (a rollback to a known bug) or put a newer stamp on it. The old "sig", over the jar alone, is for clients before this.
	 */
	static boolean newer(Map<?, ?> v, String sha) {
		if (!(v.get("stamp") instanceof Number)) {
			return false;
		}
		long s = ((Number) v.get("stamp")).longValue();
		return s > stamp && signed((s + ":" + sha.toLowerCase(java.util.Locale.ROOT)).getBytes(StandardCharsets.US_ASCII), v.get("stamp_sig"));
	}

	/** Whether [sig] (base64) is the ships' key's SHA256withRSA signature over [jar]. */
	static boolean signed(byte[] jar, Object sig) {
		try {
			Signature s = verifier();
			if (s != null) {
				s.update(jar);
			}
			return verified(s, sig);
		} catch (java.security.SignatureException e) {
			return false;
		}
	}

	/** A SHA256withRSA check against the ships' key, to be fed the jar; null when this client carries no key. */
	static Signature verifier() {
		PublicKey key = updateKey;
		if (key == null) {
			return null;
		}
		try {
			Signature s = Signature.getInstance("SHA256withRSA");
			s.initVerify(key);
			return s;
		} catch (java.security.GeneralSecurityException e) {
			return null;
		}
	}

	/** Whether [s], fed the whole jar, takes [sig] (base64). */
	static boolean verified(Signature s, Object sig) {
		if (s == null || !(sig instanceof String)) {
			return false;
		}
		try {
			return s.verify(Base64.getDecoder().decode((String) sig));
		} catch (Exception e) {
			return false;
		}
	}

	/**
	 * The public half as base64 X.509: config's client_update_key, which the build writes to academy-update-key-config.txt
	 * (another server's own key), else the committed academy-update-key.txt (`just client signing-key`); null when both are
	 * empty or missing, and in the browser, whose page is the update and which has no RSA to read a key with.
	 */
	static PublicKey loadKey() {
		return "web".equals(System.getProperty("os.name")) ? null : key(resource("/academy-update-key-config.txt"), resource("/academy-update-key.txt"));
	}

	/** The configured key where there is one, else the committed one. */
	static PublicKey key(String configured, String committed) {
		String s = configured.isEmpty() ? committed : configured;
		try {
			return s.isEmpty() ? null : KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(s)));
		} catch (Exception e) {
			System.err.println("update: no update key: " + e);
			return null;
		}
	}

	private static String resource(String name) {
		try (InputStream in = AcademyUpdate.class.getResourceAsStream(name)) {
			return in == null ? "" : new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim();
		} catch (IOException e) {
			return "";
		}
	}

	private static InputStream get(String url) throws IOException {
		java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
		c.setConnectTimeout(5000);
		c.setReadTimeout(30000);
		if (c.getResponseCode() == 429) {
			throw new Limited(url + ": HTTP 429");
		}
		if (c.getResponseCode() != 200) {
			throw new IOException(url + ": HTTP " + c.getResponseCode());
		}
		return c.getInputStream();
	}

	static String sha256(File f) throws IOException {
		return sha256(Files.readAllBytes(f.toPath()));
	}

	static String sha256(byte[] bytes) {
		return hex(digest().digest(bytes));
	}

	private static MessageDigest digest() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String hex(byte[] digest) {
		StringBuilder s = new StringBuilder();
		for (byte b : digest) {
			s.append(String.format("%02x", b));
		}
		return s.toString();
	}

	private AcademyUpdate() {
	}
}
