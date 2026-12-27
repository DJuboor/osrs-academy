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

	private static void row() {
		MiniMenu.size = 0;
		AcademyMenu.addTop("Cancel", JagString.EMPTY, (short) 1005);
		AcademyMenu.addTop("Message", JagString.of("<col=ffffff>Ni There"), (short) MiniMenu.UNKNOWN_9);
		MiniMenu.intArgs2[1] = 137 << 16 | 60;
	}
}
