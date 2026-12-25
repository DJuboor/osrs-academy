package rt4;

import net.runelite.client.ui.ClientUI;

/**
 * academy: this client takes a character over from another one that is playing it, without a logout (server
 * platform.live.Handover). The one playing asks for a ticket ([AcademyLoginToken.handover]); this one logs in with it in
 * the password's place and the opcode [LOGIN], is sent the game as the other shows it, and goes on from there.
 *
 * What only the client knows goes with it ([give], [Given]): the login it can reconnect with, the camera, the minimap's zoom,
 * the open side tab and side panel, the chat and the line being typed. From the world's word that the character has gone, the old client stands still on its last
 * picture ([left]), until whoever runs both shows the new one in its place.
 */
public final class AcademyHandover {
	/** The world's login opcode for a handover (16 logs in, 18 reconnects, 19 watches). */
	public static final int LOGIN = 20;
	/** The ticket logged in with last: a login with another password is no handover, whatever became of this one. */
	private static volatile String taking;

	/** How long the old client stands still on its last picture before it goes to its title screen after all: the new one never came. */
	static final long STILL_MS = 20_000L;
	/** A ticket's life, in which the world's logout means that the character has moved. */
	static final long TICKET_MS = 60_000L;

	private static volatile long givenUntil, stillUntil;
	private static Given taken; // on the new client, until it is in the game
	private static Runnable ready;
	private static String typed = "";

	private AcademyHandover() {
	}

	/** What goes from the client that has the character to the one that takes it: a text, as it crosses to another build. What a
	 *  later build adds goes at the end of the first part, and one that is not there reads as "". */
	static final class Given {
		String character, ticket, login, view;
		String panel = "", typed = ""; // the open side panel; "*" and the chat line being typed, "" when none is
		boolean givenBack; // the login is spent already (Remember me off): there is nothing to reconnect with, as before
		int world;
		final java.util.List<String[]> chat = new java.util.ArrayList<>(); // type, time, phrase, name, message, clan; the newest first

		String text() {
			StringBuilder b = new StringBuilder(String.join("\u0001", character, ticket, login, givenBack ? "1" : "0", String.valueOf(world), view, panel, typed));
			for (String[] line : chat) {
				b.append('\u0002').append(String.join("\u0001", line));
			}
			return b.toString();
		}

		static Given of(String text) {
			String[] parts = text.split("\u0002", -1), f = parts[0].split("\u0001", -1);
			Given g = new Given();
			g.character = f[0];
			g.ticket = f[1];
			g.login = f[2];
			g.givenBack = f[3].equals("1");
			g.world = Integer.parseInt(f[4]);
			g.view = f[5];
			g.panel = f.length > 6 ? f[6] : "";
			g.typed = f.length > 7 ? f[7] : "";
			for (int i = 1; i < parts.length; i++) {
				g.chat.add(parts[i].split("\u0001", -1));
			}
			return g;
		}
	}

	/** On the client in the game: asks the world for a ticket and answers [done] with a [Given]'s text, or null if it cannot go now. Not on the client's thread. */
	public static void give(java.util.function.Consumer<String> done) {
		if (client.gameState != 30 || AcademyWatch.on() || Player.usernameInput == null) {
			done.accept(null);
			return;
		}
		String character = Player.usernameInput.toString(), ticket = AcademyLoginToken.handover(GlobalJsonConfig.agentUrl(), AcademyAccounts.key(character));
		if (ticket == null) {
			done.accept(null);
			return;
		}
		AcademyRuneLite.clientThreadLater(() -> {
			if (client.gameState != 30) {
				done.accept(null);
				return;
			}
			Given g = new Given();
			g.character = character;
			g.ticket = ticket;
			g.login = Player.password == null ? "" : Player.password.toString();
			g.givenBack = AcademyLogin.givenBack();
			g.world = AcademyHop.currentWorld();
			g.view = AcademyRejoin.viewNow();
			ClientUI ui = net.runelite.client.RuneLite.getInstance(ClientUI.class);
			g.panel = ui == null ? "" : ui.opened();
			g.typed = AcademyChat.line();
			for (int i = 0; i < 100 && Chat.messages[i] != null; i++) {
				g.chat.add(new String[] {String.valueOf(Chat.types[i]), String.valueOf(Chat.times[i]), String.valueOf(Chat.phraseIds[i]),
					text(Chat.names[i]), text(Chat.messages[i]), text(Chat.clans[i])});
			}
			givenUntil = System.currentTimeMillis() + TICKET_MS;
			done.accept(g.text());
		});
	}

	private static String text(JagString s) {
		return s == null ? "" : s.toString();
	}

	/** The world ended this session (LoginManager.processLogout): true if the character has moved to the other client, and this one stands still. */
	static boolean left(long now) {
		if (now >= givenUntil || Protocol.logoutOnDisconnectTimer != 0) {
			return false;
		}
		givenUntil = 0;
		stillUntil = now + STILL_MS;
		if (Protocol.socket != null) {
			Protocol.socket.close();
			Protocol.socket = null;
		}
		return true;
	}

	/** The new client never came: whether the character had moved to it, when this one goes to its title screen now. */
	static boolean lost() {
		if (stillUntil == 0) {
			return false;
		}
		stillUntil = 1;
		return true;
	}

	/** Each loop and frame of a client whose character has moved: nothing runs and nothing is drawn; at the end of it the title screen. */
	static boolean still() {
		if (stillUntil == 0) {
			return false;
		}
		if (System.currentTimeMillis() < stillUntil) {
			return true;
		}
		stillUntil = 0;
		LoginManager.processLogout();
		return false;
	}

	/** On the new client: [then] runs once its title screen is ready to log in. */
	public static void whenReady(Runnable then) {
		ready = then;
	}

	/** The title screen's loop, idle: [whenReady]. */
	static void title() {
		Runnable r = ready;
		if (r != null) {
			ready = null;
			r.run();
		}
	}

	/** On the new client, its thread: takes the character over with what [give] said. */
	public static void take(String text) {
		taken = Given.of(text);
		AcademyRejoin.coveredByPage(taken.view);
		AcademyHd.takesOver();
		ClientUI ui = net.runelite.client.RuneLite.getInstance(ClientUI.class);
		if (ui != null && !taken.panel.isEmpty()) {
			ui.open(taken.panel);
		}
		take(taken.character, taken.ticket);
	}

	/** Whether the login of a [take] is still to come through. */
	public static boolean waits() {
		return taken != null;
	}

	/** The game's first loop after a [take]: the login to reconnect with, and the chat as the other client had it. */
	static void arrived() {
		Given g = taken;
		if (g == null) {
			return;
		}
		taken = null;
		Player.password = JagString.of(g.login);
		AcademyLogin.givenBack(g.givenBack);
		typed = g.typed;
		for (String[] c : g.chat) {
			Chat.restore(Integer.parseInt(c[0]), Long.parseLong(c[1]), Integer.parseInt(c[2]), word(c[3]), word(c[4]), word(c[5]));
		}
	}

	/** The game is on the screen: the line being typed, which the login's own scripts empty first. On the client's thread. */
	public static void shown() {
		AcademyChat.line(typed);
		typed = "";
	}

	private static JagString word(String s) {
		return s.isEmpty() ? null : JagString.of(s);
	}

	/** The world's answer to a [take]'s login: anything but in ends it. */
	static void answered(int reply) {
		if (reply != 2) {
			taken = null;
		}
	}

	/** On the title screen: logs in as [character] with [ticket]. On the client's thread. */
	public static void take(String character, String ticket) {
		taking = ticket;
		LoginManager.startLogin(JagString.of(character), JagString.of(ticket), 16);
	}

	/** The opcode of the login being sent: a handover's with the ticket of a [take], else a watch's, a reconnect's or a login's. */
	static int opcode(boolean reconnect) {
		return byTicket() ? LOGIN : AcademyWatch.opcode(reconnect);
	}

	/** Whether the login under way, or the last one, is by a [take]'s ticket. */
	static boolean byTicket() {
		return taking != null && Player.password != null && taking.equals(Player.password.toString());
	}
}
