package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyStaffTest {
	@Test
	public void aNameInChatOffersStaffTeleportToUnderItsFirstOption() {
		int size = MiniMenu.size, level = LoginManager.staffModLevel;
		java.util.function.Consumer<String> send = AcademyChat.send;
		String[] sent = {null};
		try {
			LoginManager.staffModLevel = 0;
			row();
			AcademyStaff.menu();
			assertEquals("a player's menu", 2, MiniMenu.size);
			LoginManager.staffModLevel = 1;
			AcademyStaff.menu();
			assertEquals(3, MiniMenu.size);
			assertEquals("the left click stays", "Message", MiniMenu.ops[2].toString());
			assertEquals("Teleport to", MiniMenu.ops[1].toString());
			AcademyChat.send = s -> sent[0] = s;
			assertTrue(AcademyStaff.doAction(1));
			assertEquals("::teleto Ni_There", sent[0]);
		} finally {
			MiniMenu.size = size;
			LoginManager.staffModLevel = level;
			AcademyChat.send = send;
		}
		assertEquals("Bob", AcademyStaff.named(589, "Add friend <col=ffffff>Bob"));
		assertNull("another screen's row", AcademyStaff.named(149, "Message Bob"));
		assertNull("a button", AcademyStaff.named(550, "Add Friend"));
	}

	@Test
	public void aClickOnAClanMemberOpensTheMenuAndKicksNobody() {
		int size = MiniMenu.size, level = LoginManager.staffModLevel;
		try {
			LoginManager.staffModLevel = 1;
			MiniMenu.size = 0;
			AcademyMenu.addTop("Cancel", JagString.EMPTY, (short) 1005);
			for (String op : new String[] {"Remove friend <col=ffffff>Bob", "Kick user <col=ffffff>Bob"}) { // 530's clan list: ops 6 to 10
				AcademyMenu.addTop(op, JagString.EMPTY, (short) MiniMenu.UNKNOWN_1003);
				MiniMenu.intArgs2[MiniMenu.size - 1] = 589 << 16 | 5;
			}
			AcademyStaff.menu();
			assertEquals("Teleport to", MiniMenu.ops[2].toString());
			assertEquals("Kick user <col=ffffff>Bob", MiniMenu.ops[3].toString());
			assertEquals("a click opens the menu", MiniMenu.UNKNOWN_1003, MiniMenu.actions[3]);
		} finally {
			MiniMenu.size = size;
			LoginManager.staffModLevel = level;
		}
	}

	/** Where the staff powers are the administrators' alone, no one else sees the row, the "/" list or /help, a moderator's crown or not. */
	@Test
	public void aLockedWorldShowsNoneOfItButToAnAdministrator() {
		int size = MiniMenu.size, level = LoginManager.staffModLevel, was = VarpDomain.varp[AcademyStaff.LOCK_VARP];
		java.util.function.Consumer<String> say = AcademyChat.say;
		java.util.function.BooleanSupplier inClan = AcademyChat.inClan;
		Player self = PlayerList.self;
		Component[][] components = InterfaceList.components;
		StringBuilder said = new StringBuilder();
		try {
			InterfaceList.components = new Component[0][];
			AcademyChat.say = said::append;
			AcademyChat.inClan = () -> false;
			VarpDomain.varp[AcademyStaff.LOCK_VARP] = 1;
			PlayerList.self = new Player();
			PlayerList.self.nameKind = AcademyNameIcons.MOD;
			for (int rank = 0; rank < 2; rank++) {
				LoginManager.staffModLevel = rank;
				row();
				AcademyStaff.menu();
				assertEquals("rank " + rank, 2, MiniMenu.size);
				assertTrue(AcademyChat.matches("/").isEmpty());
				said.setLength(0);
				assertTrue(AcademyChat.runCommand("/help"));
				assertEquals("Unknown command: /help", said.toString());
			}
			LoginManager.staffModLevel = 2;
			row();
			AcademyStaff.menu();
			assertEquals(3, MiniMenu.size);
			assertTrue(AcademyChat.matches("/").size() > 5);
			VarpDomain.varp[AcademyStaff.LOCK_VARP] = 0;
			LoginManager.staffModLevel = 0;
			assertTrue("any other world lists them", AcademyChat.matches("/").size() > 5);
		} finally {
			MiniMenu.size = size;
			LoginManager.staffModLevel = level;
			VarpDomain.varp[AcademyStaff.LOCK_VARP] = was;
			AcademyChat.say = say;
			AcademyChat.inClan = inClan;
			PlayerList.self = self;
			InterfaceList.components = components;
		}
	}

	private static void row() {
		MiniMenu.size = 0;
		AcademyMenu.addTop("Cancel", JagString.EMPTY, (short) 1005);
		AcademyMenu.addTop("Message", JagString.of("<col=ffffff>Ni There"), (short) MiniMenu.UNKNOWN_9);
		MiniMenu.intArgs2[1] = 137 << 16 | 60;
	}
}
