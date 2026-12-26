package rt4;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * academy: the world hopper's side of the client (the World Hopper plugin, net.runelite.client.plugins.worldhopper).
 *
 * The worlds are the world list's (deploy/config.py, sent by every world): each world is asked for its
 * own list too, which gives its player count (a world counts only its own), and the time its port takes to accept is
 * its ping. The list flags worlds the hopper doesn't offer (unlisted) and worlds sharing this world's accounts; any other
 * world plays a separate character.
 *
 * A hop logs out as the Logout button does, points the client at the chosen world (game and JS5 port 43594 + id, and the
 * world the agent URLs follow), checks that world's cache against the one loaded (a world running another build may
 * differ: the archives that do load again from it), then logs in with this session's username and password, which stay
 * in memory. The login screen shows why a hop's login failed. On the login screen a hop only changes the world.
 *
 * A login on the title screen (typed, one click, or AcademyRejoin's) makes the same check of its own world first
 * ([checked]): a client left open across a restart that changed the cache would draw the old one.
 */
public final class AcademyHop {
	public static final int FLAG_MEMBERS = 0x1, FLAG_UNLISTED = 0x10000, FLAG_SAME_ACCOUNTS = 0x20000, FLAG_QUESTING = 0x40000, FLAG_SAME_LOGIN = 0x80000;
	/** The flags' bits 24-30: the world's number as players see it (the server's WorldGroups.NUMBER_SHIFT); 0 from a world that predates it. */
	public static final int NUMBER_SHIFT = 24;
	/** The flags' bits 20-21: the holiday event on in the world now (the server's WorldGroups.SEASON_SHIFT): 1 Halloween, 2 Christmas,
	 *  3 Easter, 0 none or a world that predates it. */
	public static final int SEASON_SHIFT = 20;

	/** A world on the world list. */
	public static final class HopWorld {
		/** [id] sets the world's ports; [number] is the one players see (Normal 1, Express 2, ...), the id where the list has none. */
		public final int id, flags, number;
		public final String name, activity, host;
		/** Its own player count; -1 while it doesn't answer. */
		public volatile int players = -1;
		/** Milliseconds its port took to accept; -1 while it doesn't answer. */
		public volatile int ping = -1;

		HopWorld(int id, int flags, String name, String activity, String host) {
			this.id = id;
			this.flags = flags;
			int n = flags >>> NUMBER_SHIFT & 0x7f;
			this.number = n > 0 ? n : id;
			this.name = name;
			this.activity = activity;
			this.host = host;
		}

		public boolean unlisted() {
			return (flags & FLAG_UNLISTED) != 0;
		}

		/** Shares the accounts of the world that sent the list: the same character there. */
		public boolean sameAccounts() {
			return (flags & FLAG_SAME_ACCOUNTS) != 0;
		}

		public boolean members() {
			return (flags & FLAG_MEMBERS) != 0;
		}

		/** The holiday event on there: AcademySeason's HALLOWEEN, CHRISTMAS or EASTER, 0 for none. */
		public int season() {
			return flags >>> SEASON_SHIFT & 0x3;
		}

		/** The quest speedrun world (the server's platform.accounts.WorldGroups.FLAG_QUESTING): its teal star. */
		public boolean questing() {
			return (flags & FLAG_QUESTING) != 0;
		}
	}

	private static volatile List<HopWorld> worlds = Collections.emptyList();
	/** A list the test driver gives (AcademyDriver's `worlds`), read in place of the world's while set. */
	static volatile List<HopWorld> pinned;

	/** The world list as last read (empty before the first read). */
	public static List<HopWorld> worlds() {
		return worlds;
	}

	/**
	 * The worlds of [list] that take the logins of the world that sent it (the server's WorldGroups.FLAG_SAME_LOGIN: its
	 * account group, its own characters or not), by id; empty from a world that does not say.
	 */
	public static List<Integer> loginGroup(List<HopWorld> list) {
		List<Integer> out = new ArrayList<>();
		for (HopWorld w : list) {
			if ((w.flags & FLAG_SAME_LOGIN) != 0) {
				out.add(w.id);
			}
		}
		Collections.sort(out);
		return out;
	}

	/** The world this client plays on (or logs in to next). */
	public static int currentWorld() {
		return client.worldListId;
	}

	/** The number players see for world [id]: the list's, else the config's for its own world, else the id. */
	public static int number(int id) {
		HopWorld w = find(id);
		return w != null ? w.number : GlobalJsonConfig.homeNumber(id);
	}

	public static HopWorld find(int id) {
		for (HopWorld w : worlds) {
			if (w.id == id) {
				return w;
			}
		}
		return null;
	}

	/** The worlds a player may hop to from here: listed, answering, not this one; by id. */
	public static List<HopWorld> hoppable() {
		List<HopWorld> out = new ArrayList<>();
		for (HopWorld w : worlds) {
			if (!w.unlisted() && w.players >= 0 && w.id != currentWorld()) {
				out.add(w);
			}
		}
		out.sort((a, b) -> Integer.compare(a.id, b.id));
		return out;
	}

	/** The world after (or before) [from] among [worlds] (ids ascending), wrapping round; -1 if there is none. */
	public static int next(List<HopWorld> worlds, int from, boolean previous) {
		if (worlds.isEmpty()) {
			return -1;
		}
		if (previous) {
			for (int i = worlds.size() - 1; i >= 0; i--) {
				if (worlds.get(i).id < from) {
					return worlds.get(i).id;
				}
			}
			return worlds.get(worlds.size() - 1).id;
		}
		for (HopWorld w : worlds) {
			if (w.id > from) {
				return w.id;
			}
		}
		return worlds.get(0).id;
	}

	// ---- the world list ----

	/** The game (and world list) port of world [id]. */
	static int port(int id) {
		return (GlobalJsonConfig.instance != null ? GlobalJsonConfig.instance.server_port : GlobalConfig.DEFAULT_PORT) + id;
	}

	/**
	 * The address world [w] is reached at. The list names the home network's address whoever asks; a phone is on the
	 * tailnet (its config's address), and every world is on that one host, so the phone keeps the address it has.
	 */
	private static String hostOf(HopWorld w) {
		return AcademyPhone.on || w == null ? configHost() : w.host;
	}

	private static String configHost() {
		return GlobalJsonConfig.instance != null && GlobalJsonConfig.instance.ip_management != null ? GlobalJsonConfig.instance.ip_management : client.worldListHostname;
	}

	/**
	 * Reads the world list from this world, then each world's own list for its player count and ping. An unlisted one
	 * is no player's to go to, and may have no address out here: it is asked only when it is this world. Blocking (a
	 * few short connections): call it off the game thread.
	 */
	public static void refresh() {
		if (pinned != null) {
			worlds = pinned;
			return;
		}
		List<HopWorld> list;
		try {
			list = decode(request(configHost(), port(currentWorld()), null));
		} catch (IOException e) {
			return; // keep the last list
		}
		if (list == null) {
			return;
		}
		for (HopWorld w : list) {
			if (w.unlisted() && w.id != currentWorld()) {
				continue;
			}
			try {
				int[] ping = new int[1];
				List<HopWorld> own = decode(request(hostOf(w), port(w.id), ping));
				for (HopWorld o : own == null ? Collections.<HopWorld>emptyList() : own) {
					if (o.id == w.id) {
						w.players = o.players;
					}
				}
				w.ping = ping[0];
			} catch (IOException e) {
				w.players = -1;
				w.ping = -1;
			}
		}
		worlds = list;
	}

	/** The holiday event on in the current world, asked of the world itself (one short connection, off the game thread). */
	static int askSeason() throws IOException {
		int world = currentWorld();
		List<HopWorld> list = decode(request(configHost(), port(world), null));
		for (HopWorld w : list == null ? Collections.<HopWorld>emptyList() : list) {
			if (w.id == world) {
				return w.season();
			}
		}
		return AcademySeason.NONE;
	}

	/** The world list request (opcode 255, as the lobby asks): its payload; ping[0] gets the connect time in ms. */
	static byte[] request(String host, int port, int[] ping) throws IOException {
		try (Socket s = new Socket()) {
			long start = System.nanoTime();
			s.connect(new InetSocketAddress(host, port), 2000);
			if (ping != null) {
				ping[0] = (int) Math.max(1, (System.nanoTime() - start) / 1_000_000);
			}
			s.setSoTimeout(3000);
			OutputStream out = s.getOutputStream();
			out.write(new byte[] {(byte) 255, 0, 0, 0, 0});
			out.flush();
			DataInputStream in = new DataInputStream(s.getInputStream());
			int response = in.readUnsignedByte();
			if (response != 0) {
				throw new IOException("world list: response " + response);
			}
			byte[] data = new byte[in.readUnsignedShort()];
			in.readFully(data);
			return data;
		}
	}

	/** The world list's payload (WorldList.decode's format): the worlds and their players, or null if it isn't one. */
	static List<HopWorld> decode(byte[] data) {
		Buffer buf = new Buffer(data);
		if (buf.g1() != 1) {
			return null;
		}
		boolean hasWorlds = buf.g1() == 1;
		if (!hasWorlds) {
			return null;
		}
		int countries = buf.gsmarts();
		String[] countryNames = new String[countries];
		for (int i = 0; i < countries; i++) {
			buf.gsmarts();
			countryNames[i] = buf.gjstr2().toString();
		}
		int minId = buf.gsmarts();
		buf.gsmarts(); // maxId
		int size = buf.gsmarts();
		List<HopWorld> out = new ArrayList<>();
		for (int i = 0; i < size; i++) {
			int id = buf.gsmarts() + minId;
			int country = buf.g1();
			int flags = buf.g4();
			String activity = buf.gjstr2().toString();
			String host = buf.gjstr2().toString();
			String name = country < countries ? countryNames[country] : "World " + id;
			out.add(new HopWorld(id, flags, name, activity, host));
		}
		buf.g4(); // the list's checksum
		for (int i = 0; i < size; i++) {
			int id = buf.gsmarts() + minId;
			int players = buf.g2();
			for (HopWorld w : out) {
				if (w.id == id) {
					w.players = players == 65535 ? -1 : players;
				}
			}
		}
		return out;
	}

	// ---- the hop ----

	private static final int IDLE = 0, LOGOUT = 1, SWITCH = 2, MASTER = 3, SYNC = 4, LOGIN = 5, LOGGING_IN = 6, CHECK = 7, LOAD = 8;
	private static final long LOGOUT_MS = 12_000, MASTER_MS = 20_000, SYNC_MS = 120_000, RETRY_MS = 1_000;
	private static final int RETRIES = 10; // the world logged out of gives the account back once its save has landed
	/** The archives the client fetches whole while it loads (client.mainLoad): a changed one is fetched whole again. */
	private static final int[] FETCHED_WHOLE = {2, 3, 12, 13, 16, 17, 18, 19, 20, 21, 22, 24, 25, 26, 27};

	private static int state = IDLE, from, retries;
	private static HopWorld target;
	private static boolean login;
	private static JagString asName, asPassword; // a hop to another character: who it logs in as (hopAs)
	private static long since;
	private static Js5NetRequest masterRequest;
	private static boolean[] changed;
	private static boolean[] unfinished; // archives reloaded and not yet read again (reinit): they are owed it whatever comes next

	// ---- a login's check of its own world ----

	/** How long a login waits for the world to say what its archives are. */
	static final long CHECK_MS = 5_000;

	/** What the world said of its archives: its master index, or null for none; [away] when nothing is there to ask. */
	static final class Answer {
		volatile boolean done;
		byte[] master;
		boolean away;
	}

	private static Runnable then; // the login that waits for the check or its files; null in a hop
	private static boolean tryAgain; // it is tried again by itself: not worth a login while the world is away
	private static Answer answer;

	/**
	 * Runs [login] once the loaded archives are this world's: its master index is read, and what changed loads again. The
	 * login goes ahead all the same when the world does not say in [CHECK_MS], or the files do not come in [SYNC_MS]. A
	 * world that is away takes no login either, on the same port: with [again] (a rejoin, which asks every two seconds) it
	 * is left out then, or the world could come back between the two and be logged in to unchecked. A login asked for
	 * while one waits takes its place.
	 */
	static void checked(Runnable login, boolean again) {
		if (state != IDLE && then == null) { // a hop, which makes the check itself
			login.run();
			return;
		}
		then = login;
		tryAgain = again;
		if (state != IDLE) {
			return;
		}
		answer = ask(configHost(), port(currentWorld()));
		since = System.currentTimeMillis();
		state = CHECK;
	}

	/** The login that waits for the check is given up. */
	static void forget() {
		if (then != null) {
			then = null;
			state = IDLE;
		}
	}

	/** The login that waited, or nothing when [leaveOut]. */
	private static void go(boolean leaveOut) {
		Runnable login = then;
		then = null;
		state = IDLE;
		if (!leaveOut) {
			login.run();
		}
	}

	/**
	 * Asks the world at [host]:[port] for its master index, off the game thread and on a connection of its own: the
	 * client's (Js5NetQueue) sees that a world hung up only after 30 silent seconds, so across a restart it may be one
	 * that will never answer.
	 */
	static Answer ask(String host, int port) {
		Answer a = new Answer();
		Thread t = new Thread(() -> {
			try {
				a.master = master(host, port);
			} catch (SocketTimeoutException e) { // there, or a network that drops what it is sent: not known to be away
			} catch (IOException e) {
				a.away = true;
			}
			a.done = true;
		}, "world-files");
		t.setDaemon(true);
		t.start();
		return a;
	}

	/** The master index of the world at [host]:[port] as a Js5NetRequest holds it (its type and length, then each
	 *  archive's checksum and version); null when the world answers and serves none. */
	private static byte[] master(String host, int port) throws IOException {
		try (Socket s = new Socket()) {
			s.connect(new InetSocketAddress(host, port), 3000);
			s.setSoTimeout(3000);
			DataInputStream in = new DataInputStream(s.getInputStream());
			OutputStream out = s.getOutputStream();
			out.write(new byte[] {15, 0, 0, 530 >> 8, (byte) 530}); // client.js5Connect's handshake
			if (in.readUnsignedByte() != 0) {
				return null;
			}
			out.write(new byte[] {1, (byte) 255, 0, (byte) 255}); // Js5NetQueue's urgent request: archive 255, group 255
			in.readFully(new byte[3]);
			byte[] data = new byte[5];
			in.readFully(data);
			int length = (data[1] & 0xff) << 24 | (data[2] & 0xff) << 16 | (data[3] & 0xff) << 8 | data[4] & 0xff;
			if (data[0] != 0 || length <= 0 || length > 512 - 8) { // a block's worth: past it the bytes are marked every 512
				return null;
			}
			data = java.util.Arrays.copyOf(data, 5 + length);
			in.readFully(data, 5, length);
			return data;
		}
	}

	/** The check's next step: the login goes on, or the changed archives load first. */
	private static void check(long now) {
		if (state == CHECK) {
			if (!answer.done && now - since <= CHECK_MS) {
				return;
			}
			byte[] master = answer.done ? answer.master : null;
			if (master == null) {
				go(tryAgain && answer.done && answer.away);
				return;
			}
			client.academyJs5Again(); // the files come over a connection to the world that answered
			if (!differs(master)) {
				go(false);
				return;
			}
			status("Loading the new game files...");
			since = now;
			state = LOAD;
		}
		if (reloaded()) {
			reinit(changed);
			go(false);
		} else if (now - since > SYNC_MS) {
			go(false);
		}
	}

	/** The archives that differ from [master]'s begin to load again; whether any does. */
	private static boolean differs(byte[] master) {
		changed = either(changedArchives(master), unfinished);
		for (boolean c : changed) {
			if (c) {
				unfinished = changed;
				reload(master, changed);
				return true;
			}
		}
		return false;
	}

	/** [a], and what is true in [b] (null: none) among them. */
	static boolean[] either(boolean[] a, boolean[] b) {
		boolean[] out = a.clone();
		for (int i = 0; b != null && i < out.length && i < b.length; i++) {
			out[i] |= b[i];
		}
		return out;
	}

	// ---- the hop's steps ----

	public static boolean hopping() {
		return state != IDLE;
	}

	/** Starts a hop to world [id] (on the game thread): null, or why it can't. */
	public static String hop(int id) {
		if (state == IDLE && find(id) != null && id == currentWorld()) {
			return "You're already on World " + find(id).number + ".";
		}
		return start(id, null, null);
	}

	/**
	 * Starts a hop to world [id] as the character [name], logged in with [password] (the account's Remember-me token:
	 * rt4.AcademyCharacters, the World Hopper's Characters tab). The world may be this one (another character here), and on
	 * the login screen the hop logs in too. Null, or why it can't.
	 */
	public static String hopAs(int id, String name, String password) {
		return start(id, name, password);
	}

	private static String start(int id, String name, String password) {
		if (then != null) { // a login was waiting for its check: the person chose a world instead
			then = null;
			state = IDLE;
		}
		if (state != IDLE) {
			return "You're already hopping to World " + target.number + ".";
		}
		HopWorld w = find(id);
		if (w == null) {
			return "World " + number(id) + " isn't on the world list.";
		}
		asName = name == null ? null : JagString.of(name);
		asPassword = password == null ? null : JagString.of(password);
		if (client.gameState == 30) {
			// the Logout button (182:6), as MiniMenu sends it: the world says no in combat or mid-teleport
			Protocol.outboundBuffer.p1isaac(10);
			Protocol.outboundBuffer.p4(182 << 16 | 6);
			login = true;
			state = LOGOUT;
		} else if (client.gameState == 10 && LoginManager.step == 0) {
			login = asName != null; // on the login screen a hop only changes the world, unless it is to a character
			state = SWITCH;
		} else {
			return "You can't hop right now.";
		}
		target = w;
		from = currentWorld();
		retries = 0;
		since = System.currentTimeMillis();
		return null;
	}

	/** The hop is off (the world wouldn't log the player out: it said why in the chat). */
	public static void cancel() {
		if (state == LOGOUT) {
			state = IDLE;
		}
	}

	/** Every client loop: the hop's next step. */
	public static void loop() {
		if (state == IDLE) {
			return;
		}
		long now = System.currentTimeMillis();
		if (state == CHECK || state == LOAD) {
			check(now);
			return;
		}
		if (state == LOGOUT) {
			if (client.gameState == 10) {
				state = SWITCH;
			} else if (now - since > LOGOUT_MS) {
				state = IDLE;
				AcademyRuneLite.gameMessage("You couldn't log out to hop worlds.");
			}
			return;
		}
		if (state == SWITCH) {
			point(target.id, hostOf(target));
			status("Hopping to World " + target.number + "...");
			masterRequest = null;
			since = now;
			state = MASTER;
		}
		if (state == MASTER) {
			if (masterRequest == null && !client.js5NetQueue.isUrgentRequestQueueFull()) {
				masterRequest = client.js5NetQueue.read(255, (byte) 0, 255, true);
			}
			if (masterRequest == null || masterRequest.incomplete) {
				if (now - since > MASTER_MS) {
					HopWorld back = find(from);
					point(from, hostOf(back));
					fail("World " + target.number + " isn't answering.");
				}
				return;
			}
			byte[] data = masterRequest.getData();
			if (differs(data)) {
				status("Loading World " + target.number + "'s game files...");
				since = now;
				state = SYNC;
			} else if (login) {
				state = LOGIN;
			} else {
				state = IDLE;
				status("World " + target.number + " selected.");
			}
		}
		if (state == SYNC) {
			if (!reloaded()) {
				if (now - since > SYNC_MS) {
					fail("World " + target.number + "'s game files didn't load.");
				}
				return;
			}
			reinit(changed);
			if (login) {
				state = LOGIN;
			} else {
				state = IDLE;
				status("World " + target.number + " selected.");
			}
		}
		if (state == LOGIN) {
			if (now - since < 0) {
				return; // waiting to retry
			}
			LoginManager.startLogin(asName != null ? asName : Player.usernameInput, asPassword != null ? asPassword : Player.password, 16);
			asName = asPassword = null; // startLogin keeps them as this session's, for the next hop
			status("Logging in to World " + target.number + "...");
			state = LOGGING_IN;
			return;
		}
		if (state == LOGGING_IN) {
			if (LoginManager.reply == 2 || client.gameState == 25 || client.gameState == 28 || client.gameState == 30) {
				state = IDLE;
				return;
			}
			if (LoginManager.step != 0 || LoginManager.reply == -3) {
				return;
			}
			if (LoginManager.reply == 5 && target.sameAccounts() && retries++ < RETRIES) {
				status("Waiting for World " + number(from) + " to save your character...");
				since = now + RETRY_MS;
				state = LOGIN;
				return;
			}
			// a watch's refusal says its own line (AcademyWatch.onReply)
			fail(AcademyWatch.on() ? AcademyLogin.status() : "World " + target.number + ": " + AcademyLogin.status());
		}
	}

	private static void fail(String why) {
		state = IDLE;
		if (client.gameState == 30) {
			AcademyRuneLite.gameMessage(why);
		} else {
			status(why);
		}
	}

	private static void status(String s) {
		if (client.gameState != 30) {
			AcademyLogin.setStatus(s);
		}
	}

	/** Points the client at world [id] on [host]: the login, the JS5 connection (broken now, made again there) and the URLs. */
	private static void point(int id, String host) {
		client.worldListId = id;
		Player.worldId = id;
		GlobalJsonConfig c = GlobalJsonConfig.instance;
		if (c != null) {
			c.world = id;
			c.ip_address = host;
			c.ip_management = host;
			c.wl_port = port(id);
			c.js5_port = port(id);
		}
		client.worldListHostname = host;
		client.hostname = host;
		client.worldListDefaultPort = client.worldListAlternatePort = client.worldListPort = port(id);
		client.defaultPort = client.alternatePort = client.port = port(id);
		client.js5NetQueue.errors = 0; // no back-off: this break is no error
		client.js5NetQueue.breakConnection(); // its next loop fails, and the client connects again, to this world's port
	}

	/** The archives whose checksum in [master] (a master index) differs from the loaded archive's. */
	static boolean[] changedArchives(byte[] master) {
		boolean[] out = new boolean[(master.length - 5) / 8];
		for (int a = 0; a < out.length; a++) {
			Js5 js5 = archive(a);
			if (js5 == null) {
				continue;
			}
			int at = 5 + a * 8;
			int crc = (master[at] & 0xff) << 24 | (master[at + 1] & 0xff) << 16 | (master[at + 2] & 0xff) << 8 | master[at + 3] & 0xff;
			out[a] = js5.capacity() < 0 || js5.getChecksum() != crc;
		}
		return out;
	}

	/** The changed archives from the new master index: new providers, and the archives load their index and groups again. */
	private static void reload(byte[] master, boolean[] changed) {
		client.js5MasterIndex.academyReplace(master, changed);
		for (int a = 0; a < changed.length; a++) {
			Js5 js5 = archive(a);
			if (!changed[a] || js5 == null) {
				continue;
			}
			Cache cache = client.cacheData != null ? new Cache(a, client.cacheData, client.cacheIndexes[a], 1000000) : null;
			client.js5Providers[a] = client.js5MasterIndex.getResourceProvider(a, client.masterCache, cache);
			if (a != 6 && a != 14) { // as client.mainLoad's createJs5: every archive but music and sound effects prefetches
				client.js5Providers[a].prefetchAll();
			}
			js5.academyReset(client.js5Providers[a]);
		}
	}

	/** Every changed archive has its index again, and those the client keeps whole are whole. */
	private static boolean reloaded() {
		boolean ready = true;
		for (int a = 0; a < changed.length; a++) {
			Js5 js5 = archive(a);
			if (!changed[a] || js5 == null) {
				continue;
			}
			if (js5.capacity() < 0) {
				ready = false;
				continue;
			}
			for (int whole : FETCHED_WHOLE) {
				if (whole == a && !js5.fetchAll()) {
					ready = false;
				}
			}
		}
		return ready;
	}

	/** The type lists that keep a count from their archive count again; every decoded type is dropped. */
	private static void reinit(boolean[] changed) {
		if (changed.length > 2 && changed[2]) {
			FloTypeList.init(client.js5Archive2);
			IdkTypeList.init(client.js5Archive7, client.js5Archive2);
			VarpTypeList.init(client.js5Archive2);
		}
		if (changed.length > 19 && changed[19]) {
			ObjTypeList.init(client.js5Archive19, Fonts.p11FullSoftware, client.js5Archive7);
		}
		if (changed.length > 3 && changed[3]) {
			InterfaceList.init(client.js5Archive13, client.js5Archive8, client.js5Archive3, client.js5Archive7);
		}
		client.unload();
		unfinished = null;
	}

	private static Js5 archive(int a) {
		if (a >= 28) {
			return null;
		}
		try {
			return (Js5) client.class.getField("js5Archive" + a).get(null);
		} catch (ReflectiveOperationException e) {
			return null;
		}
	}

	private AcademyHop() {
	}
}
