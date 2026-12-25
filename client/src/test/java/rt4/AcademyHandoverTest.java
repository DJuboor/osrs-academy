package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Test;

/** A character taken over from another client: what goes with it, and which logout means that it has gone. */
public class AcademyHandoverTest {
	@After
	public void off() {
		java.util.Arrays.fill(Chat.messages, null);
		Protocol.logoutOnDisconnectTimer = 0;
	}

	/** What the old client gives reads the same on the new one, with an empty login and chat lines that have no name. */
	@Test
	public void whatIsGivenIsWhatIsTaken() {
		AcademyHandover.Given g = new AcademyHandover.Given();
		g.character = "zander";
		g.ticket = "abc";
		g.login = "";
		g.givenBack = true;
		g.world = 6;
		g.view = "1024,300,0,Inventory";
		g.panel = "Configuration";
		g.typed = "*hel";
		g.chat.add(new String[] {"0", "1000", "-1", "", "Welcome, <col=ff0000>you</col>.", ""});
		AcademyHandover.Given t = AcademyHandover.Given.of(g.text());
		assertEquals("zander abc  true 6 1024,300,0,Inventory Configuration *hel", t.character + " " + t.ticket + " " + t.login + " " + t.givenBack + " " + t.world + " " + t.view + " " + t.panel + " " + t.typed);
		assertArrayEquals(g.chat.get(0), t.chat.get(0));
	}

	/** The old chat goes under what the new client has been told already, in its order. */
	@Test
	public void theChatGoesUnderTheNewLines() {
		Chat.messages[0] = JagString.of("new");
		Chat.restore(2, 20, -1, JagString.of("Wren"), JagString.of("later"), null);
		Chat.restore(0, 10, -1, null, JagString.of("sooner"), null);
		assertEquals("later", Chat.messages[1].toString());
		assertEquals("Wren", Chat.names[1].toString());
		assertEquals("sooner", Chat.messages[2].toString());
		assertNull(Chat.messages[3]);
	}

	/** With no ticket asked for, a logout is a logout. */
	@Test
	public void aLogoutWithNoTicketIsOne() {
		assertFalse(AcademyHandover.left(1_000L));
		assertFalse(AcademyHandover.still());
	}

	/** A ticket's login that never reached the world leaves the next login, with a password, an ordinary one. */
	@Test
	public void onlyTheTicketsOwnLoginIsAHandover() {
		JagString was = Player.password;
		int world = Player.worldId;
		try {
			Player.worldId = 1;
			AcademyHandover.take("someone", "ABCDEFGHIJKLMNOPQRST");
			assertEquals(AcademyHandover.LOGIN, AcademyHandover.opcode(false));
			assertEquals("tried again", AcademyHandover.LOGIN, AcademyHandover.opcode(false));
			Player.password = JagString.of("hunter22");
			assertEquals(16, AcademyHandover.opcode(false));
		} finally {
			LoginManager.stop();
			Player.password = was;
			Player.worldId = world;
		}
	}
}
