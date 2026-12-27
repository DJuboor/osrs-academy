package rt4;

/**
 * academy: one copy of a player's settings on the world for every client they play from, the desktop's and the phone's
 * (the server's platform.live.ClientSettings, GET and PUT /api/player/settings, each with the login's secret): All Settings' rows (not the world's own,
 * which it keeps per player already), the RuneLite plugins' config and the left-click swaps. At each login the client
 * reads the copy and takes it over its own; what it changes after goes back a second later. A world with no copy yet
 * is given the desktop's settings; never a phone's, whose fresh defaults would otherwise wipe the desktop's (a player's
 * report: "all settings and plugin things should sync effortlessly between the two").
 */
public final class AcademySync {
	static final String ROWS = "settings", PLUGINS = "plugins", SWAPS = "swaps";
	private static final long SEND_AFTER_MS = 1000;
	private static final com.google.gson.Gson GSON = new com.google.gson.Gson();

	private static String login; // the name and session key whose copy was read
	private static String url, key; // where that copy is, and the key it is asked for with
	private static boolean reading, applying, shared; // shared: the world keeps a copy this client keeps in step
	private static int refusals;
	private static long retryAt;
	private static volatile long changedAt; // the first change not sent yet (0: none); a plugin saves on its own threads
	private static String sent; // the copy as last sent
	private static int unsent; // sends in a row the world did not take
	private static long sendAt; // when the next one may go

	private AcademySync() {
	}

	/** A setting was saved here (All Settings, a plugin's config, a swap): sent a second on, with what follows it. */
	public static void changed() {
		if (!applying && changedAt == 0) {
			changedAt = System.currentTimeMillis();
		}
	}

	/** Every logic frame, on the game thread: the copy read once a login, and changes sent. */
	static void frame() {
		long now = System.currentTimeMillis();
		String k = AcademySession.key();
		if (client.gameState == 30 && k != null && PlayerList.self != null && PlayerList.self.username != null) {
			String name = PlayerList.self.username.toString();
			if (!(name + k).equals(login) && !reading && now >= retryAt) {
				read(name, k);
			}
		}
		if (shared && (unsent == 0 || client.gameState == 30) && due(now)) {
			String body = GSON.toJson(snapshot());
			if (!body.equals(sent)) {
				sent = body;
				String u = url, kk = key;
				new Thread(() -> send(u, kk, body), "academy-sync").start();
			}
		}
	}

	/** Whether a change is to be sent now; it counts as sent then, until the world's answer says otherwise ({@link #answered}). */
	static boolean due(long now) {
		if (changedAt == 0 || now - changedAt < SEND_AFTER_MS || now < sendAt) {
			return false;
		}
		changedAt = 0;
		return true;
	}

	/**
	 * The world's answer to a copy sent (0: none came). One it did not take, as while the player is moved to the next server,
	 * goes again as it is by then, later each time; one it calls wrong (400) would be as wrong again.
	 */
	static void answered(int code, long now) {
		if (code == 200 || code == 400) {
			unsent = 0;
			sendAt = 0;
			return;
		}
		sent = null;
		sendAt = now + AcademySession.retryAfterMs(unsent++);
		if (changedAt == 0) {
			changedAt = 1;
		}
	}

	private static void read(String name, String k) {
		reading = true;
		String u;
		try {
			u = GlobalJsonConfig.agentUrl() + "/api/player/settings?name=" + java.net.URLEncoder.encode(name, "UTF-8");
		} catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
		new Thread(() -> {
			java.util.Map<?, ?> copy = null;
			String why = null;
			try {
				java.net.HttpURLConnection c = open(u, k);
				if (c.getResponseCode() == 200) {
					try (java.io.InputStreamReader in = new java.io.InputStreamReader(c.getInputStream(), java.nio.charset.StandardCharsets.UTF_8)) {
						copy = GSON.fromJson(in, java.util.Map.class);
					}
				} else {
					why = "HTTP " + c.getResponseCode();
				}
			} catch (Exception e) {
				why = e.toString();
			}
			java.util.Map<?, ?> got = copy;
			String failed = why;
			AcademyRuneLite.clientThreadLater(() -> {
				reading = false;
				if (got == null) { // an older world, or none reached: this login plays on its own settings; asked again later
					if (refusals == 0) {
						System.err.println("academy sync: settings not read: " + failed);
					}
					retryAt = System.currentTimeMillis() + AcademySession.retryAfterMs(refusals++);
					return;
				}
				refusals = 0;
				login = name + k;
				url = u;
				key = k;
				shared = keeps(got);
				if (!got.isEmpty()) {
					take(got);
				}
				sent = null;
				changedAt = shared ? 1 : 0; // the copy as this client now has it, sent back once (a seed, or what it adds)
			});
		}, "academy-sync").start();
	}

	/** Whether this client keeps the world's copy in step: one the world has, or the desktop's own as its first. */
	static boolean keeps(java.util.Map<?, ?> copy) {
		return !copy.isEmpty() || !AcademyPhone.on;
	}

	/** A request for the copy: the session key and the login's secret, without which the world neither reads nor keeps it. */
	static java.net.HttpURLConnection open(String u, String k) throws java.io.IOException {
		java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
		c.setConnectTimeout(5000);
		c.setReadTimeout(10000);
		c.setRequestProperty("X-Academy-Key", k);
		c.setRequestProperty("X-Academy-Login", AcademySession.loginSecret());
		return c;
	}

	private static void send(String u, String k, String body) {
		int code = 0;
		try {
			java.net.HttpURLConnection c = open(u, k);
			c.setRequestMethod("PUT");
			c.setDoOutput(true);
			c.setRequestProperty("Content-Type", "application/json");
			try (java.io.OutputStream out = c.getOutputStream()) {
				out.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
			}
			code = c.getResponseCode();
			if (code != 200) {
				System.err.println("academy sync: settings not kept: " + code);
			}
		} catch (Exception e) {
			System.err.println("academy sync: settings not sent: " + e);
		}
		int answer = code;
		AcademyRuneLite.clientThreadLater(() -> answered(answer, System.currentTimeMillis()));
	}

	/** This client's settings as the copy holds them. */
	static java.util.Map<String, Object> snapshot() {
		java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
		m.put(ROWS, AcademySettings.shared());
		if (net.runelite.client.RuneLite.isRunning()) {
			m.put(PLUGINS, net.runelite.client.RuneLite.configManager().shared());
		}
		m.put(SWAPS, AcademyMenu.swapsCopy());
		return m;
	}

	/** The world's copy taken over this client's own, and kept here too. */
	static void take(java.util.Map<?, ?> copy) {
		applying = true;
		try {
			if (copy.get(ROWS) instanceof java.util.Map) {
				AcademySettings.take((java.util.Map<?, ?>) copy.get(ROWS));
				AcademySettings.save();
			}
			if (copy.get(SWAPS) instanceof java.util.Map) {
				AcademyMenu.takeSwaps((java.util.Map<?, ?>) copy.get(SWAPS));
			}
			if (copy.get(PLUGINS) instanceof java.util.Map && net.runelite.client.RuneLite.isRunning()) {
				net.runelite.client.RuneLite.configManager().take((java.util.Map<?, ?>) copy.get(PLUGINS));
				startOrStopPlugins();
			}
		} finally {
			applying = false;
		}
	}

	/** Each plugin running as its config now says (a plugin switched on or off on the other client). */
	private static void startOrStopPlugins() {
		net.runelite.client.plugins.PluginManager plugins = net.runelite.client.RuneLite.getInstance(net.runelite.client.plugins.PluginManager.class);
		for (net.runelite.client.plugins.Plugin p : plugins.getPlugins()) {
			boolean on = plugins.isPluginEnabled(p);
			if (on == plugins.isPluginActive(p)) {
				continue;
			}
			try {
				if (on) {
					plugins.startPlugin(p);
				} else {
					plugins.stopPlugin(p);
				}
			} catch (Exception | LinkageError e) {
				System.err.println("academy sync: plugin " + p.getClass().getSimpleName() + " not " + (on ? "started" : "stopped") + ": " + e);
			}
		}
	}
}
