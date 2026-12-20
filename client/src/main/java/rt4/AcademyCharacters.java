package rt4;

import com.google.gson.Gson;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * academy: the login screen's character list (the server's platform.accounts.Characters): one account, its characters on every
 * world of its group, each with its world, combat and total level. Asked of the world's agent layer with the account's
 * "Remember me" token (POST /api/characters), never a password; a new character is made the same way
 * (/api/characters/create). A character is played by connecting to its world and logging in with its name and the
 * account's token. The answers come on a thread of their own; the login screen reads [state] each frame.
 */
public final class AcademyCharacters {
	/** One character, as the list shows it. */
	public static final class Char {
		public final String name, world;
		public final int worldId, number, combat, total;
		public final boolean online;
		/** Who plays it now: "you" (at a game client), "ai" (your AI) or "nobody". */
		public final String driver;

		public Char(String name, String world, int worldId, int number, int combat, int total, boolean online, String driver) {
			this.name = name;
			this.world = world;
			this.worldId = worldId;
			this.number = number;
			this.combat = combat;
			this.total = total;
			this.online = online;
			this.driver = driver;
		}
	}

	/** A world a character can be made on. */
	public static final class World {
		public final String key;
		public final int id, number;

		public World(String key, int id, int number) {
			this.key = key;
			this.id = id;
			this.number = number;
		}
	}

	/**
	 * One character as the lists show it (one row a character, everywhere): its name and its worlds,
	 * the main one first (the most progress), a world it never really played ([stub]) last.
	 */
	public static final class Group {
		public final String name;
		public final List<Char> worlds;

		Group(String name, List<Char> worlds) {
			this.name = name;
			this.worlds = worlds;
		}

		/** The world a click on the row plays: the one with the most progress. */
		public Char main() {
			return worlds.get(0);
		}
	}

	/** A name as the game shows it ("walk_alt" is "Walk Alt"). */
	public static String shownName(String name) {
		StringBuilder b = new StringBuilder();
		for (String w : name.replace('_', ' ').split(" ")) {
			if (!w.isEmpty()) {
				b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
			}
		}
		return b.toString();
	}

	/** What choosing a world does with the selected character (character first, then the world). */
	public enum Plan {
		/** It is played there already: nothing to do. */
		NOTHING,
		/** No character selected: the world hopper's own hop. */
		HOP,
		/** The selected character goes to that world (a hop as it, or its login from the login screen). */
		PLAY,
		/** The selected character has no save there: it is made there first (the limits of create_character), then played. */
		MAKE_THEN_PLAY
	}

	/** What choosing world [world] does, with [selected] chosen ("" or null: none) while [playing] plays world
	 *  [current] ([loggedIn]), the account's characters being [chars]. */
	public static Plan plan(String selected, String playing, int current, boolean loggedIn, List<Char> chars, int world) {
		if (selected == null || selected.isEmpty()) {
			return Plan.HOP;
		}
		if (loggedIn && selected.equals(playing) && world == current) {
			return Plan.NOTHING;
		}
		for (Char c : chars) {
			if (c.name.equals(selected) && c.worldId == world) {
				return Plan.PLAY;
			}
		}
		return Plan.MAKE_THEN_PLAY;
	}

	/** A total a new character has (every skill 1, Hitpoints 10), and below which nothing was played. */
	static final int NEW_TOTAL = 34;

	/** Whether [c] is an empty stub: made on a world (or seen once) and never really played there. */
	public static boolean stub(Char c) {
		return c.combat <= 3 && c.total <= NEW_TOTAL && !c.online && !"ai".equals(c.driver);
	}

	/** [chars] one group a name, the most progressed character first; in a group, played worlds before stubs, then by
	 *  total, combat and world. */
	public static List<Group> groups(List<Char> chars) {
		Map<String, List<Char>> by = new LinkedHashMap<>();
		for (Char c : chars) {
			by.computeIfAbsent(c.name, k -> new ArrayList<>()).add(c);
		}
		java.util.Comparator<Char> best = java.util.Comparator.<Char>comparingInt(c -> stub(c) ? 1 : 0)
			.thenComparing(java.util.Comparator.<Char>comparingInt(c -> c.total).reversed())
			.thenComparing(java.util.Comparator.<Char>comparingInt(c -> c.combat).reversed())
			.thenComparingInt(c -> c.number);
		List<Group> out = new ArrayList<>();
		for (Map.Entry<String, List<Char>> e : by.entrySet()) {
			List<Char> ws = new ArrayList<>(e.getValue());
			ws.sort(best);
			out.add(new Group(e.getKey(), ws));
		}
		out.sort(java.util.Comparator.<Group, Char>comparing(Group::main, best).thenComparing(g -> g.name));
		return out;
	}

	/** What the list is doing: asking, shown, or why it can't be. */
	public static volatile String state = "";
	public static volatile String account = "";
	public static volatile List<Char> list = Collections.emptyList();
	public static volatile List<World> worlds = Collections.emptyList();
	/** A character just made (name, world id), for the login screen to play; null when none. */
	static volatile Char made;
	public static volatile boolean busy;
	/** Told (off the game thread) whenever an answer came: the World Hopper's Characters tab redraws. */
	public static volatile Runnable listener;

	private AcademyCharacters() {
	}

	/** Asks for [player]'s characters with its [token] on a thread of its own. */
	public static void load(String base, String player, String token) {
		busy = true;
		state = "Loading your characters...";
		run(() -> {
			if (AcademyHop.worlds().isEmpty()) {
				AcademyHop.refresh(); // a character on another world is played by a hop there, which needs the list
			}
			Map<?, ?> m = post(base + "/api/characters", map("player", player, "token", token));
			if (m == null || m.get("characters") == null) {
				state = m != null && m.get("error") != null ? String.valueOf(m.get("error")) : "The world did not answer. Try again.";
				return;
			}
			account = String.valueOf(m.get("account"));
			List<World> ws = new ArrayList<>();
			for (Object o : (List<?>) m.get("worlds")) {
				Map<?, ?> w = (Map<?, ?>) o;
				ws.add(new World(String.valueOf(w.get("world")), num(w.get("id")), num(w.get("number"))));
			}
			list = chars(m);
			worlds = ws;
			state = "";
			AcademyLogin.forgetJoined(account, list); // a remembered login joined to this account is one of its characters now
		});
	}

	/** The characters of an answer from /api/characters. */
	static List<Char> chars(Map<?, ?> m) {
		List<Char> chars = new ArrayList<>();
		for (Object o : (List<?>) m.get("characters")) {
			Map<?, ?> c = (Map<?, ?>) o;
			chars.add(new Char(String.valueOf(c.get("name")), String.valueOf(c.get("world")), num(c.get("worldId")), num(c.get("number")),
				num(c.get("combat")), num(c.get("total")), Boolean.TRUE.equals(c.get("online")), String.valueOf(c.get("driver"))));
		}
		return chars;
	}

	/**
	 * Adds [character], a character made before accounts held several, to [player]'s account with its own [password],
	 * once (/api/characters/link; the website's Account page does the same). [done] gets null when it joined (the list
	 * is the account's new one), else the world's reason ("x belongs to account y; unlink it there first").
	 */
	public static void link(String base, String player, String token, String character, String password, java.util.function.Consumer<String> done) {
		busy = true;
		state = "Adding " + character + "...";
		run(() -> {
			Map<?, ?> m = post(base + "/api/characters/link", map("player", player, "token", token, "character", character, "characterPassword", password));
			if (m == null || m.get("characters") == null) {
				state = m != null && m.get("error") != null ? String.valueOf(m.get("error")) : "The world did not answer. Try again.";
				done.accept(state);
				return;
			}
			list = chars(m);
			state = "";
			done.accept(null);
		});
	}

	/** Makes the character [name] on [world] for [player]'s account; [made] holds it once the world says so. */
	static void create(String base, String player, String token, World world, String name) {
		create(base, player, token, world, name, c -> made = c);
	}

	/** Makes the character [name] on [world] for [player]'s account; [done] gets it once the world says so. */
	public static void create(String base, String player, String token, World world, String name, java.util.function.Consumer<Char> done) {
		busy = true;
		state = "Creating your character...";
		run(() -> {
			Map<?, ?> m = post(base + "/api/characters/create", map("player", player, "token", token, "world", world.key, "name", name));
			Object c = m == null ? null : m.get("character");
			if (c == null) {
				state = m != null && m.get("error") != null ? String.valueOf(m.get("error")) : "The world did not answer. Try again.";
				return;
			}
			String full = String.valueOf(c);
			done.accept(new Char(full.substring(0, full.indexOf('@')), world.key, world.id, world.number, 3, 0, false, "nobody"));
			state = "";
		});
	}

	/**
	 * Deletes [g], each world of it, for [player]'s account (/api/characters/delete: the account's [password], and its
	 * [code] where two-factor is on, as the website's Account page asks). [done] gets the world's last answer: {ok} once
	 * every world's is gone, the list then the account's new one; else its refusal ({error, why}); null when it did not answer.
	 */
	static void delete(String base, String player, String token, Group g, String password, String code, java.util.function.Consumer<Map<?, ?>> done) {
		busy = true;
		run(() -> {
			Map<?, ?> m = null;
			try {
				for (Char c : g.worlds) {
					m = post(base + "/api/characters/delete", map("player", player, "token", token, "character", c.name + "@" + c.world,
						"confirm", c.name, "password", password, "code", code));
					if (m == null || !Boolean.TRUE.equals(m.get("ok"))) {
						return;
					}
					if (m.get("characters") != null) {
						list = chars(m);
					}
				}
			} finally {
				done.accept(m);
			}
		});
	}

	private static void run(Runnable r) {
		Thread t = new Thread(() -> {
			try {
				r.run();
			} catch (RuntimeException e) {
				state = "The world's answer was not understood.";
			} finally {
				busy = false;
				Runnable l = listener;
				if (l != null) {
					l.run();
				}
			}
		}, "academy-characters");
		t.setDaemon(true);
		t.start();
	}

	private static int num(Object o) {
		return o instanceof Number ? ((Number) o).intValue() : 0;
	}

	static Map<String, String> map(String... kv) {
		Map<String, String> m = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2) {
			m.put(kv[i], kv[i + 1]);
		}
		return m;
	}

	/**
	 * [m] with its error as a sentence for the login screen. The TLS proxy answers a world it can't reach with a JSON-RPC
	 * error ({code, data: {restarting, retry_after}, message}), which would otherwise show as that raw map.
	 */
	static Map<?, ?> plain(Map<?, ?> m) {
		if (m == null || !(m.get("error") instanceof Map)) {
			return m;
		}
		Map<?, ?> e = (Map<?, ?>) m.get("error");
		Object data = e.get("data");
		boolean restarting = data instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) data).get("restarting"));
		Map<Object, Object> out = new LinkedHashMap<>(m);
		out.put("error", restarting ? "The world is restarting. Try again in a minute." : "The world did not answer. Try again.");
		return out;
	}

	/** The world's JSON answer, an error's included; null when it did not answer. */
	static Map<?, ?> post(String url, Map<String, String> body) {
		try {
			HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
			c.setConnectTimeout(5000);
			c.setReadTimeout(10000);
			c.setRequestMethod("POST");
			c.setDoOutput(true);
			c.setRequestProperty("Content-Type", "application/json");
			try (OutputStream out = c.getOutputStream()) {
				out.write(new Gson().toJson(body).getBytes(StandardCharsets.UTF_8));
			}
			int code = c.getResponseCode();
			try (InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
				return in == null ? null : plain(new Gson().fromJson(AcademyHttp.text(in), Map.class));
			}
		} catch (Exception e) {
			System.err.println("academy characters: " + e);
			return null;
		}
	}
}
