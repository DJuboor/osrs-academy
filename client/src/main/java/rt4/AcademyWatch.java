package rt4;

/**
 * academy: watch mode (rs-world platform.live.Watch): this client shows one of the account's characters as it sees it,
 * while the AI playing it keeps the controls. A watch is a login of that character with the account's Remember-me token
 * and the login opcode [LOGIN] (LoginManager); the world attaches the connection as a watcher, which nothing it clicks
 * moves. Another character is watched by logging in again (AcademyHop.hopAs, the World Hopper's hop to a character),
 * and Take over is the ordinary login of the watched character (its AI goes on as the co-pilot).
 *
 * Started by `--watch <character>` on the command line (or -Dacademy.watch=<character>): the client logs in as the account
 * this computer last played with Remember me on this world, watching that character. While watching, a logout the world
 * sends (the character left the world, or relogged) brings the client back to its title screen, where it tries again every
 * [RETRY_MS] until the character is back; the player's own Logout ends the watch.
 */
public final class AcademyWatch {
	/** The world's login opcode for a watch (16 logs in, 18 reconnects). */
	public static final int LOGIN = 19;
	/** The world's reply: the character is not in this world (rs-world AuthResponse.NotInWorld). */
	public static final int NOT_IN_WORLD = 23;
	static final long RETRY_MS = 5000L;

	/** Whether this client's logins are watches, and of whom (the world's key: "walk_alt"); null: none. */
	private static volatile boolean on;
	private static volatile String target;
	/** What the watch logs in with: the Remember-me token of the account this computer last played with Remember me, or a
	 *  camera's look at this one character (ACADEMY_WATCH_TOKEN in the environment: rs-world platform.accounts.WatchTokens). */
	private static String token = System.getenv("ACADEMY_WATCH_TOKEN");
	private static final boolean CAMERA = token != null;
	/** When the next try at the watch's login goes (on the title screen); 0: now. */
	private static long nextTry;
	/** The character this client played before its watch began, and its world: Back to me's; null: none. */
	private static String home;
	private static int homeWorld;
	private static String status = "";

	private AcademyWatch() {
	}

	/** At the client's start: `--watch <character>` in [args], or -Dacademy.watch, makes the first login a watch of it. */
	public static void start(String[] args) {
		String name = System.getProperty("academy.watch");
		for (int i = 0; args != null && i < args.length - 1; i++) {
			if ("--watch".equals(args[i])) {
				name = args[i + 1];
			}
		}
		if (name != null && !name.trim().isEmpty()) {
			on = true;
			target = key(name);
		}
	}

	/** The world's key of a name: lower case, spaces as underscores; a world after an @ is dropped (the client's own world is watched). */
	static String key(String name) {
		String n = name.trim();
		int at = n.indexOf('@');
		return (at >= 0 ? n.substring(0, at) : n).toLowerCase().replace(' ', '_');
	}

	/** Whether this client watches (or is about to). */
	public static boolean on() {
		return on;
	}

	/** The character watched, or null. */
	public static String target() {
		return on ? target : null;
	}

	/** The login opcode LoginManager sends: a watch's, else a reconnect's or a login's. */
	public static int opcode(boolean reconnect) {
		return on ? LOGIN : reconnect ? 18 : 16;
	}

	/** Watches [name] (the board's row, a hotkey): from the game, a logout and the watch's login; null, or why it can't. */
	public static String watch(String name) {
		return watch(name, AcademyHop.currentWorld());
	}

	/** academy: watches [name] on world [world] (the Agents panel: a character on another world is watched by a hop there). */
	public static String watch(String name, int world) {
		String t = tokenFor();
		if (t == null) {
			return "Log in once with Remember me ticked to watch your characters.";
		}
		if (!on && client.gameState == 30 && PlayerList.self != null && PlayerList.self.username != null) {
			home = key(PlayerList.self.username.toString());
			homeWorld = AcademyHop.currentWorld();
		}
		on = true;
		target = key(name);
		token = t;
		nextTry = 0;
		if (client.gameState == 30 || world != AcademyHop.currentWorld()) {
			return AcademyHop.hopAs(world, target, token);
		}
		return null; // the title screen: the next frame logs in
	}

	/** Take over: the watched character's own login (the AI goes on as the co-pilot); null, or why it can't. */
	public static String takeOver() {
		String name = target, t = token != null ? token : tokenFor();
		if (!on || name == null || t == null) {
			return "Nothing is being watched.";
		}
		on = false;
		return AcademyHop.hopAs(AcademyHop.currentWorld(), name, t);
	}

	/** academy: take over [name] on world [world] (the Agents panel): its own login there, its AI going on as the
	 *  co-pilot; null, or why it can't. */
	public static String takeOver(String name, int world) {
		String t = token != null ? token : tokenFor();
		if (t == null) {
			return "Log in once with Remember me ticked to take over your characters.";
		}
		on = false;
		return AcademyHop.hopAs(world, key(name), t);
	}

	/**
	 * Back to me (the watch's strip): the watch ends and this client logs in as the character it played before the watch,
	 * else the one the title screen logs in; null, or why it can't.
	 */
	public static String backToMe() {
		String t = token != null ? token : tokenFor();
		String me = home != null ? home : AcademyLogin.selected();
		int world = home != null ? homeWorld : AcademyLogin.selectedWorld();
		if (t == null || me == null) {
			return "Log in once with Remember me ticked to go back to your character.";
		}
		on = false;
		home = null;
		return AcademyHop.hopAs(world > 0 ? world : AcademyHop.currentWorld(), key(me), t);
	}

	/** The player's own Logout (MiniMenu, the Logout tab's door): the watch ends there, not tried again. */
	public static void loggedOutByPlayer() {
		if (!AcademyHop.hopping()) {
			on = false;
		}
	}

	/** The account's Remember-me token on this world, or null. */
	private static String tokenFor() {
		AcademyAccounts.Account a = AcademyLogin.remembered();
		return a == null ? null : a.token;
	}

	/** Every client loop: on the title screen, the watch's login (at the start, and again after the world let it go). */
	public static void frame() {
		if (!on || client.gameState != 10 || LoginManager.step != 0 || AcademyHop.hopping() || System.currentTimeMillis() < nextTry) {
			return;
		}
		if (token == null) {
			token = tokenFor();
			if (token == null) {
				status = "Log in once with Remember me ticked to watch " + AcademyCharacters.shownName(target) + ".";
				AcademyLogin.setStatus(status);
				nextTry = System.currentTimeMillis() + RETRY_MS;
				return;
			}
		}
		nextTry = System.currentTimeMillis() + RETRY_MS; // a refused login's wait; a login that goes through is in the game first
		if (CAMERA) { // it stays on the world its config names, at the address there: no world list, no hop
			LoginManager.startLogin(JagString.of(target), JagString.of(token), 16);
			return;
		}
		String why = AcademyHop.hopAs(AcademyHop.currentWorld(), target, token);
		if (why != null) {
			AcademyLogin.setStatus(why);
		}
	}

	/** The world's reply to a watch's login (AcademyLogin.onReply): its line on the title screen, or null to show the usual. */
	static String onReply(int reply) {
		if (!on || reply == 2 || reply == 1 || reply == 21 || reply == 29) {
			return null;
		}
		String who = AcademyCharacters.shownName(target);
		nextTry = System.currentTimeMillis() + RETRY_MS;
		switch (reply) {
			case NOT_IN_WORLD:
				return "Watching " + who + " once it is in this world";
			case 9:
				return "You are watching as many characters\nas you can at once (5).";
			case 3:
			case 4:
				on = false; // the token or the account is refused: the title screen as ever
				return null;
			default:
				return null;
		}
	}
}
