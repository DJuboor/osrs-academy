package rt4;

/**
 * academy: the session key the world makes at login and sends this client as two varps (the server's core.live.Access). The
 * client shows it on its own per-player requests to the world's HTTP (the quest helper, the co-pilot tab) in the
 * X-Academy-Key header; a world with an operator token answers those only to the player's own client. A world that sends
 * no key (an older one) gets no header, and answers as it always did.
 */
public final class AcademySession {
	private static final int VARP_KEY_HI = 3996, VARP_KEY_LO = 3997; // the server's Access: clear of the rune pouch's 3440-3444
	private static final int VARP_OWNER = 3998; // the server's Access: 1 when this player is one of the world's owners
	private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();
	private static volatile String loginSecret = "";

	private AcademySession() {
	}

	/** The key as the world compares it (16 hex digits), or null before the world has sent one. */
	public static String key() {
		int hi = VarpDomain.varp[VARP_KEY_HI], lo = VarpDomain.varp[VARP_KEY_LO];
		return hi == 0 || lo == 0 ? null : String.format("%08x%08x", hi, lo);
	}

	/**
	 * A new login secret: 32 random hex digits that go only inside the login's RSA block (the server's Login.secret), and
	 * with the request for a login token (Access.requireLogin). The session key arrives as varps an eavesdropper on the
	 * game connection can read; this never crosses it in the clear, so a sniffed key alone mints no token.
	 */
	public static String newLoginSecret() {
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < 4; i++) {
			s.append(String.format("%08x", RANDOM.nextInt()));
		}
		loginSecret = s.toString();
		return loginSecret;
	}

	/** The secret the last login sent ("" before any). */
	public static String loginSecret() {
		return loginSecret;
	}

	/** Puts the key on a request for this player's own data. */
	public static void sign(java.net.URLConnection c) {
		String key = key();
		if (key != null) {
			c.setRequestProperty("X-Academy-Key", key);
		}
	}

	/** Puts the key and this login's secret on a request for something that outlives the session (an AI token). */
	public static void signLogin(java.net.URLConnection c) {
		sign(c);
		if (!loginSecret.isEmpty()) {
			c.setRequestProperty("X-Academy-Login", loginSecret);
		}
	}

	/** Whether the world told this client its player is one of the world's owners (only then is the owner panel asked for). */
	public static boolean owner() {
		return VarpDomain.varp[VARP_OWNER] == 1;
	}

	/** The wait after [refusals] requests in a row the world refused or failed: 2, 4, 8 ... seconds, at most a minute
	 *  (the quest helper and the co-pilot tab: a refused client once asked every second all night). */
	public static long retryAfterMs(int refusals) {
		return Math.min(60_000L, 1000L << Math.min(refusals, 6));
	}
}
