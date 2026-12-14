package rt4;

import com.google.gson.Gson;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * academy: the account's agents and characters on every world (the server's AccountAgents.mine), for the AI Spectator's
 * Agents panel and the title screen. Asked of this world's agent layer, which answers for every world of its group from
 * the group's shared tables: with the account's Remember-me token (POST /api/agents/mine {player, token}: the title
 * screen, a watch) or this login's session key (GET ?player=). Its arithmetic is here too: a status's word, a world's
 * label, and what the title screen says of the account's AIs before the login.
 */
public final class AcademyAgents {
	/** One character: name@world, its world, its status (running, waiting, paused, stopping: an AI plays it; online:
	 *  the person; offline), its action line, and the agent that owns it (null: the player's own). In the world that
	 *  answered, while it is there: its hitpoints, its Wilderness level (0 outside) and the skill it trains now (null:
	 *  none); there, its total level and its overall rank now and when yesterday ended (null: not known). */
	public static final class Char {
		public String character, name, world, worldName, status, line, goal, agent, skill;
		public int worldId, number;
		public Integer hp, maxHp, wilderness, total, rank, rankYesterday;
	}

	/** An agent: its status and world (its most active character's), the machine it runs on, its characters. */
	public static final class Agent {
		public String name, status, machine, world, worldName;
		public Integer worldId, number;
		public List<Char> characters = new ArrayList<>();
	}

	/** The world that answered. */
	public static final class Here {
		public int id, number;
		public String name;
	}

	/** The answer: the account, its own characters, its agents. */
	public static final class View {
		public String account;
		public Here here;
		public List<Char> own = new ArrayList<>();
		public List<Agent> agents = new ArrayList<>();
	}

	private AcademyAgents() {
	}

	// ---- the arithmetic ----

	/** Whether an AI plays a character of [status] now. */
	public static boolean ai(String status) {
		return "running".equals(status) || "waiting".equals(status) || "paused".equals(status) || "stopping".equals(status);
	}

	/** A status as the panel says it: Running, Paused, Waiting, Stopping, Online (the person plays it), Offline. */
	public static String word(String status) {
		if (status == null || status.isEmpty()) {
			return "Offline";
		}
		return Character.toUpperCase(status.charAt(0)) + status.substring(1);
	}

	/** A world as the panel shows it: "Quest (8)". */
	public static String world(String name, int number) {
		return (name == null || name.isEmpty() ? "World" : name) + " (" + number + ")";
	}

	/** A world as a sentence says it: "Quest (world 8)". */
	public static String worldLong(String name, int number) {
		return (name == null || name.isEmpty() ? "World " + number : name + " (world " + number + ")");
	}

	/** Every character an AI plays now, the player's own first, then each agent's. */
	public static List<Char> playing(View v) {
		List<Char> out = new ArrayList<>();
		if (v == null) {
			return out;
		}
		for (Char c : v.own) {
			if (ai(c.status)) {
				out.add(c);
			}
		}
		for (Agent a : v.agents) {
			for (Char c : a.characters) {
				if (ai(c.status)) {
					out.add(c);
				}
			}
		}
		return out;
	}

	/** The character named [name] (the world's key) an AI plays now, on whichever world; null when none. */
	public static Char aiPlays(View v, String name) {
		for (Char c : playing(v)) {
			if (c.name.equals(name)) {
				return c;
			}
		}
		return null;
	}

	/**
	 * What the title screen says of the account's AIs, or null when none plays: the character about to log in
	 * ([selected]) when an AI plays it ("Your AI is playing Kestrel on Quest (world 8)"), else the one AI playing ("Agent
	 * woody is playing Woody Alt on Quest (world 8)"), else how many and where ("2 agents running: Quest, Express"; the
	 * player's own co-pilot counts as one).
	 */
	public static String summary(View v, String selected) {
		List<Char> all = playing(v);
		if (all.isEmpty()) {
			return null;
		}
		Char mine = selected == null ? null : aiPlays(v, selected);
		Char one = mine != null ? mine : all.size() == 1 ? all.get(0) : null;
		if (one != null) {
			String who = one.agent == null ? "Your AI" : "Agent " + one.agent;
			String doing = "paused".equals(one.status) ? " has paused " : " is playing ";
			return who + doing + AcademyCharacters.shownName(one.name) + " on " + worldLong(one.worldName, one.number);
		}
		Set<String> players = new LinkedHashSet<>(), worlds = new LinkedHashSet<>();
		for (Char c : all) {
			players.add(c.agent == null ? "" : c.agent);
			worlds.add(c.worldName);
		}
		return players.size() + (players.size() == 1 ? " agent" : " agents") + " running: " + String.join(", ", worlds);
	}

	// ---- asking the world ----

	/** An answer the test driver gives (AcademyDriver's `agents`), the Agents panel's in place of the world's while set. */
	public static volatile View pinned;

	/** The last answer the title screen asked for (null: none yet, or no remembered account). */
	public static volatile View last;
	/** Whose answer [last] is (the account's key). */
	public static volatile String lastFor;
	private static volatile boolean asking;
	private static volatile long askedAt;
	/** How often the title screen asks again. */
	static final long AGAIN_MS = 10_000L;

	/** The title screen, every frame: asks for [player]'s with its [token] now and then, on a thread of its own. */
	public static void poll(String player, String token) {
		if (player == null || token == null) {
			last = null;
			return;
		}
		if (!player.equals(lastFor)) {
			last = null;
			askedAt = 0;
		}
		long now = System.currentTimeMillis();
		if (asking || now - askedAt < AGAIN_MS) {
			return;
		}
		asking = true;
		askedAt = now;
		String base = GlobalJsonConfig.agentUrl();
		Thread t = new Thread(() -> {
			try {
				View v = withToken(base, player, token);
				last = v;
				lastFor = player;
			} finally {
				asking = false;
			}
		}, "academy-agents");
		t.setDaemon(true);
		t.start();
	}

	/** The world's answer with the Remember-me [token]; null when it refused or did not answer. Blocking. */
	public static View withToken(String base, String player, String token) {
		Map<String, String> body = new LinkedHashMap<>();
		body.put("player", player);
		body.put("token", token);
		return post(base + "/api/agents/mine", body);
	}

	/** The world's answer with this login's session key; null when it refused or did not answer. Blocking. */
	public static View withSession(String base, String player) {
		try {
			HttpURLConnection c = (HttpURLConnection) new URL(base + "/api/agents/mine?player=" + URLEncoder.encode(player, "UTF-8")).openConnection();
			c.setConnectTimeout(3000);
			c.setReadTimeout(8000);
			AcademySession.sign(c);
			if (c.getResponseCode() != 200) {
				return null;
			}
			try (InputStream in = c.getInputStream()) {
				return new Gson().fromJson(AcademyHttp.text(in), View.class);
			}
		} catch (Exception e) {
			return null;
		}
	}

	/**
	 * POST /api/agents/mine/[cmd] (pause, resume, stop) for [character]: with the Remember-me [token], else signed with
	 * the session key and this login's secret. Null when done, else the world's reason. Blocking.
	 */
	public static String command(String base, String player, String token, String cmd, String character) {
		Map<String, String> body = new LinkedHashMap<>();
		body.put("player", player);
		if (token != null) {
			body.put("token", token);
		}
		body.put("character", character);
		try {
			HttpURLConnection c = (HttpURLConnection) new URL(base + "/api/agents/mine/" + cmd).openConnection();
			c.setConnectTimeout(3000);
			c.setReadTimeout(8000);
			c.setRequestMethod("POST");
			if (token == null) {
				AcademySession.signLogin(c);
			}
			c.setDoOutput(true);
			c.setRequestProperty("Content-Type", "application/json");
			try (OutputStream out = c.getOutputStream()) {
				out.write(new Gson().toJson(body).getBytes(StandardCharsets.UTF_8));
			}
			int code = c.getResponseCode();
			if (code == 200) {
				return null;
			}
			try (InputStream in = c.getErrorStream()) {
				Map<?, ?> m = in == null ? null : new Gson().fromJson(AcademyHttp.text(in), Map.class);
				return m != null && m.get("error") != null ? String.valueOf(m.get("error")) : "Refused (" + code + ")";
			}
		} catch (Exception e) {
			return "The world didn't answer: try again.";
		}
	}

	private static View post(String url, Map<String, String> body) {
		try {
			HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
			c.setConnectTimeout(3000);
			c.setReadTimeout(8000);
			c.setRequestMethod("POST");
			c.setDoOutput(true);
			c.setRequestProperty("Content-Type", "application/json");
			try (OutputStream out = c.getOutputStream()) {
				out.write(new Gson().toJson(body).getBytes(StandardCharsets.UTF_8));
			}
			if (c.getResponseCode() != 200) {
				return null;
			}
			try (InputStream in = c.getInputStream()) {
				return new Gson().fromJson(AcademyHttp.text(in), View.class);
			}
		} catch (Exception e) {
			return null;
		}
	}
}
