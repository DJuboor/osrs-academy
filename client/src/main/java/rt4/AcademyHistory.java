package rt4;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.client.RuneLite;
import net.runelite.client.config.ConfigManager;

/**
 * academy: a copy on the world of what the plugins have gathered for a character (loot, XP, farming, its banks), one for each computer or browser
 * it is played from (the server's platform.live.ClientHistory, /api/player/history). Every client keeps its own history and sends it as it
 * changes; it reads the world's only where it has never played this character: a reinstalled Windows, a new computer, a browser that
 * cleared its storage. What the operator put back for the player (restored) is taken once by every client.
 */
public final class AcademyHistory {
	private static final int MAX = 500 * 1024; // the server's limit is a little over
	private static final long EVERY_MS = 2 * 60_000L, AFTER_LOGOUT_MS = 4000;
	private static final String GROUP = "academy", TAKEN = "taken", DEVICE = "rsprofile.@device";
	private static final com.google.gson.Gson GSON = new com.google.gson.Gson();

	private static String login, profile, url, key; // the login whose copy is kept in step
	private static boolean busy, left;
	private static int refusals;
	private static long nextAt;
	private static String sent;

	private AcademyHistory() {
	}

	/** Every logic frame, on the game thread. */
	static void frame() {
		if (!RuneLite.isRunning() || busy) {
			return;
		}
		long now = System.currentTimeMillis();
		String k = AcademySession.key(), p = RuneLite.configManager().getRSProfileKey();
		boolean in = client.gameState == 30;
		if (in && k != null && p != null && PlayerList.self != null && PlayerList.self.username != null) {
			String name = PlayerList.self.username.toString();
			if (!(name + k).equals(login)) {
				if (now >= nextAt) {
					read(name, k, p);
				}
				return;
			}
			left = false;
		}
		if (login == null) {
			return;
		}
		if (!in && !left && client.gameState == 10) { // logged out: the plugins save what they have, and it goes too
			left = true;
			nextAt = now + AFTER_LOGOUT_MS;
		}
		if (now >= nextAt && (in || left)) {
			nextAt = left ? Long.MAX_VALUE : now + EVERY_MS;
			send();
		}
	}

	private static void read(String name, String k, String p) {
		busy = true;
		String u;
		try {
			u = GlobalJsonConfig.agentUrl() + "/api/player/history?name=" + java.net.URLEncoder.encode(name, "UTF-8");
		} catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
		new Thread(() -> {
			Map<?, ?> answer = null;
			String why = null;
			try {
				java.net.HttpURLConnection c = AcademySync.open(u, k);
				if (c.getResponseCode() == 200) {
					try (java.io.InputStreamReader in = new java.io.InputStreamReader(c.getInputStream(), java.nio.charset.StandardCharsets.UTF_8)) {
						answer = GSON.fromJson(in, Map.class);
					}
				} else {
					why = "HTTP " + c.getResponseCode();
				}
			} catch (Exception e) {
				why = e.toString();
			}
			Map<?, ?> got = answer;
			String failed = why;
			AcademyRuneLite.clientThreadLater(() -> {
				busy = false;
				if (got == null) { // nothing is sent before the world's copies were read: a new computer's empty history is no history
					if (refusals == 0) {
						System.err.println("academy history: not read: " + failed);
					}
					nextAt = System.currentTimeMillis() + AcademySession.retryAfterMs(refusals++);
					return;
				}
				if (!p.equals(RuneLite.configManager().getRSProfileKey())) {
					return;
				}
				refusals = 0;
				take(RuneLite.configManager(), p, got);
				login = name + k;
				profile = p;
				url = u;
				key = k;
				sent = null;
				left = false;
				nextAt = System.currentTimeMillis() + 10_000;
			});
		}, "academy-history").start();
	}

	/** The world's answer into this client's history: its copies where this client never had this character, and what was put back for it once. */
	public static void take(ConfigManager config, String p, Map<?, ?> answer) {
		String taken = config.getConfiguration(GROUP, p, TAKEN);
		List<Map<String, String>> into = new ArrayList<>();
		StringBuilder now = new StringBuilder(taken == null ? "1" : taken);
		if (taken == null && answer.get("copies") instanceof List) {
			for (Object o : (List<?>) answer.get("copies")) {
				into.add(strings(o));
			}
		}
		if (answer.get("restored") instanceof Map) {
			for (Map.Entry<?, ?> e : ((Map<?, ?>) answer.get("restored")).entrySet()) {
				if (!("," + now + ",").contains("," + e.getKey() + ",")) {
					into.add(strings(e.getValue()));
					now.append(',').append(e.getKey());
				}
			}
		}
		if (!into.isEmpty()) {
			config.takeHistory(p, into);
		}
		if (!now.toString().equals(taken)) {
			config.setConfiguration(GROUP, p, TAKEN, now.toString());
		}
	}

	private static Map<String, String> strings(Object o) {
		Map<String, String> m = new HashMap<>();
		if (o instanceof Map) {
			((Map<?, ?>) o).forEach((k, v) -> {
				if (v instanceof String && !String.valueOf(k).endsWith("." + TAKEN)) {
					m.put(String.valueOf(k), (String) v);
				}
			});
		}
		return m;
	}

	/** This computer's (or browser's) name for its copy: made once, and lost with the history, so that an empty one never goes over a full one. */
	static String device(ConfigManager config) {
		String id = config.getConfiguration(GROUP, DEVICE, "id");
		if (id == null) {
			id = String.format("%016x", new java.security.SecureRandom().nextLong()); // a long: the browser's Java cannot write a BigInteger this way, and the game ended
			config.setConfiguration(GROUP, DEVICE, "id", id);
		}
		return id;
	}

	/** The request that keeps [p]'s history, or null when it is too large even without the banks. */
	static String body(ConfigManager config, String p) {
		for (boolean banks : new boolean[] {true, false}) {
			Map<String, Object> m = new java.util.LinkedHashMap<>();
			m.put("device", device(config));
			m.put("keys", config.history(p, banks));
			String s = GSON.toJson(m);
			if (s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= MAX) {
				return s;
			}
		}
		return null;
	}

	private static void send() {
		String body = body(RuneLite.configManager(), profile), u = url, k = key;
		if (body == null || body.equals(sent)) {
			return;
		}
		busy = true;
		new Thread(() -> {
			int code = 0;
			try {
				java.net.HttpURLConnection c = AcademySync.open(u, k);
				c.setRequestMethod("PUT");
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json");
				try (java.io.OutputStream out = c.getOutputStream()) {
					out.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
				}
				code = c.getResponseCode();
			} catch (Exception e) {
				// sent again with the next change, or at the next turn
			}
			int answer = code;
			AcademyRuneLite.clientThreadLater(() -> {
				busy = false;
				sent = answer == 200 ? body : sent;
			});
		}, "academy-history").start();
	}
}
