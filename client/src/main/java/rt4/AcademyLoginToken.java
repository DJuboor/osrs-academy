package rt4;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * academy: the world's side of "Remember me" (the server's platform.accounts.LoginTokens) over its agent layer's HTTP. A token
 * is asked for once a login is in, signed with the session key the world sent and the secret the login carried inside its
 * RSA block ([AcademySession]: the key alone can be read off the game connection); the client keeps it and
 * logs in with it in place of the password. "Remove from this computer" revokes it, the token itself the proof.
 */
public final class AcademyLoginToken {
	private static final long KEY_WAIT_MS = 60_000L;

	private AcademyLoginToken() {
	}

	/** A token for [player] on this device, or null (refused, no answer, or a world that keeps none). */
	static String issue(String base, String player, String key, String secret, String device) {
		try {
			Map<?, ?> m = post(base + "/api/login-token?player=" + URLEncoder.encode(player, "UTF-8"), key, secret, map("device", device));
			Object t = m == null ? null : m.get("token");
			return t instanceof String && ((String) t).matches("[0-9A-Za-z]{20}") ? (String) t : null;
		} catch (IOException e) {
			System.err.println("academy login: no login token: " + e);
			return null;
		}
	}

	/**
	 * A ticket for another client to take [player] over from this one while it plays (server platform.live.Handover): good
	 * once, for a minute; null if the world gave none. The client it is for logs in with it ([AcademyHandover]).
	 */
	static String handover(String base, String player) {
		try {
			Map<?, ?> m = post(base + "/api/login-token/handover?player=" + URLEncoder.encode(player, "UTF-8"), AcademySession.key(), AcademySession.loginSecret(), map());
			Object t = m == null ? null : m.get("ticket");
			return t instanceof String && ((String) t).matches("[0-9A-Za-z]{20}") ? (String) t : null;
		} catch (IOException e) {
			System.err.println("academy handover: no ticket: " + e);
			return null;
		}
	}

	/** Asks the world to forget [token]; whether it did. */
	static boolean revoke(String base, String player, String token) {
		try {
			Map<?, ?> m = post(base + "/api/login-token/revoke", null, null, map("player", player, "token", token));
			return m != null && Boolean.TRUE.equals(m.get("revoked"));
		} catch (IOException e) {
			System.err.println("academy login: the world did not revoke the token: " + e);
			return false;
		}
	}

	/**
	 * Once this login's session key has come (a few ticks after it), a token for [player]; null if none came. [stale] is
	 * the key the varps held when the login went through: the last session's, which stay until the world sends the new
	 * one, and which the world refuses (a second login in one client session got no token). A refusal is
	 * tried again while the wait lasts: the world resends the key to a client it refused.
	 */
	static void issueWhenKeyed(String base, String player, String stale, java.util.function.Consumer<String> done) {
		Thread t = new Thread(() -> {
			long until = System.currentTimeMillis() + KEY_WAIT_MS;
			String token = null;
			while (token == null && System.currentTimeMillis() < until) {
				String key = AcademySession.key();
				if (key != null && !key.equals(stale)) {
					token = issue(base, player, key, AcademySession.loginSecret(), System.getProperty("os.name", ""));
				}
				if (token == null) {
					try {
						Thread.sleep(key == null || key.equals(stale) ? 250 : 2000);
					} catch (InterruptedException e) {
						return;
					}
				}
			}
			done.accept(token);
		}, "login-token");
		t.setDaemon(true);
		t.start();
	}

	/** Revokes on a thread of its own: the title screen does not wait for the world. */
	static void revokeLater(String base, String player, String token) {
		Thread t = new Thread(() -> revoke(base, player, token), "login-token-revoke");
		t.setDaemon(true);
		t.start();
	}

	private static Map<String, String> map(String... kv) {
		Map<String, String> m = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2) {
			m.put(kv[i], kv[i + 1]);
		}
		return m;
	}

	private static Map<?, ?> post(String url, String key, String secret, Map<String, String> body) throws IOException {
		HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
		c.setConnectTimeout(5000);
		c.setReadTimeout(10000);
		c.setRequestMethod("POST");
		c.setDoOutput(true);
		c.setRequestProperty("Content-Type", "application/json");
		if (key != null) {
			c.setRequestProperty("X-Academy-Key", key);
		}
		if (secret != null) {
			c.setRequestProperty("X-Academy-Login", secret);
		}
		try (OutputStream out = c.getOutputStream()) {
			out.write(new Gson().toJson(body).getBytes(StandardCharsets.UTF_8));
		}
		int code = c.getResponseCode();
		try (InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
			if (code >= 400 || in == null) {
				return null;
			}
			return new Gson().fromJson(AcademyHttp.text(in), Map.class);
		}
	}
}
