package rt4;

/**
 * academy: back into the game after a ship's restart by itself (deploys
 * are never held for it). A session that closed as the world's update timer ran out (the world's logout, or its dropped
 * connection, with the timer at its end) logs the same character into the same world again: "Rejoining after the
 * update..." on the title screen and a login every two seconds while the world is restarting (it answers 14, or does
 * not answer at all), for up to five minutes: the world's boot is the wait, not the gap between tries. The world back,
 * what its ship changed in the cache loads before the login (AcademyHop.checked).
 *
 * The login is the one this client already holds for 530's own reconnect and for a hop (Player.usernameInput and
 * Player.password, kept by LoginManager.startLogin until the next login): Remember me's token, or the typed password
 * on a world that takes it as the game login. Nothing more is kept, nor kept longer. A sign-in without Remember me gave
 * its one-time token back once the character was in (AcademyLogin.onReply), so there is nothing to log in with: the title
 * screen says so and nothing is tried. The person's own click or key on the title screen stops it, as does a hop to
 * another world; it waits while a client update is staged, which relaunches and logs back in itself (AcademyUpdate,
 * AcademyLogin.handleResume).
 */
final class AcademyRejoin {
	static final long WINDOW_MS = 5 * 60_000L, EVERY_MS = 2_000L;
	/** The update timer's last 15 seconds, in client loops (Player.rebootTimer: the world's 600 ms ticks x 30). */
	static final int END_LOOPS = 15 * 50;
	static final String LINE = "Rejoining after the update...\nClick to cancel.";
	static final String GAVE_UP = "The world is not back yet.\nPlease log in again in a minute.";
	static final String NO_LOGIN = "The world was updated: please log in again.\n(Remember me was off.)";

	enum Act { NONE, TRY, GIVE_UP }

	private static boolean on;
	private static long until, next;
	private static int world;

	private AcademyRejoin() {
	}

	/** Whether a session that closed with the update timer at [rebootLoops] (0: no timer ran) closed in the update. */
	static boolean updateEnded(int rebootLoops) {
		return rebootLoops > 0 && rebootLoops <= END_LOOPS;
	}

	/** The rejoin starts, for world [w] at [now]; the first login a few seconds on (the world has only just gone). */
	static void start(int w, long now) {
		on = true;
		world = w;
		until = now + WINDOW_MS;
		next = now + EVERY_MS;
	}

	/**
	 * Each title-screen loop: a login now ([TRY]), the five minutes up ([GIVE_UP]), or nothing. [busy]: a login, hop or
	 * sign-in under way; [updating]: a client update is staged (its relaunch logs back in); [w]: the world chosen now.
	 */
	static Act tick(long now, boolean busy, boolean updating, int w) {
		if (!on) {
			return Act.NONE;
		}
		if (w != world) { // the person hopped: their choice
			on = false;
			return Act.NONE;
		}
		if (now > until) {
			on = false;
			return Act.GIVE_UP;
		}
		if (busy || updating || now < next) {
			return Act.NONE;
		}
		next = now + EVERY_MS;
		return Act.TRY;
	}

	/** The world's answer to a login: in (2) or a refusal (3, 4, 6 ...) ends the rejoin; the world still coming back does not. */
	static void answered(int reply) {
		if (on && !comingBack(reply)) {
			on = false;
		}
	}

	/** Whether [reply] is the world still restarting, or the login still under way: tried again (no answer at all is too). */
	static boolean comingBack(int reply) {
		switch (reply) {
			case 1: // a delayed login, still going
			case 5: // the session before the restart still held
			case 8: case 13: case 14: case 20: case 21: // login server offline, could not log in, being updated, just left, profile not loaded
				return true;
			default:
				return false;
		}
	}

	/** The person's own click or key, or the game reached: no login goes on by itself. */
	static void stop() {
		on = false;
	}

	static boolean on() {
		return on;
	}
}
