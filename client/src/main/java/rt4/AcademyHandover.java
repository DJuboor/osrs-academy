package rt4;

/**
 * academy: this client takes a character over from another one that is playing it, without a logout (server
 * platform.live.Handover). The one playing asks for a ticket ([AcademyLoginToken.handover]); this one logs in with it in
 * the password's place and the opcode [LOGIN], is sent the game as the other shows it, and goes on from there.
 */
public final class AcademyHandover {
	/** The world's login opcode for a handover (16 logs in, 18 reconnects, 19 watches). */
	public static final int LOGIN = 20;
	private static volatile boolean taking;

	private AcademyHandover() {
	}

	/** On the title screen: logs in as [character] with [ticket]. On the client's thread. */
	public static void take(String character, String ticket) {
		taking = true;
		LoginManager.startLogin(JagString.of(character), JagString.of(ticket), 16);
	}

	/** The opcode of the login being sent: a handover's once for each [take], else a watch's, a reconnect's or a login's. */
	static int opcode(boolean reconnect) {
		if (taking) {
			taking = false;
			return LOGIN;
		}
		return AcademyWatch.opcode(reconnect);
	}
}
