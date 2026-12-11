package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyChatQuickChatTest {
	private static Component layer(int index, int parent) {
		Component c = new Component();
		c.id = 137 << 16 | index;
		c.type = 0;
		c.overlayer = parent < 0 ? -1 : 137 << 16 | parent;
		return c;
	}

	@Test
	public void theChatBoxNeverShowsQuickChat() {
		// 530's 137: the quick chat panel (0) with its Close button (4), the chat (50) with the bubble's button (52)
		Component[] chatbox = new Component[53];
		chatbox[0] = layer(0, -1);
		chatbox[4] = layer(4, 0);
		chatbox[4].ops = new JagString[] {JagString.of("Close Quick Chat")};
		chatbox[50] = layer(50, -1);
		chatbox[52] = layer(52, 50);
		chatbox[52].ops = new JagString[] {JagString.of("Public Quick Chat"), JagString.of("Clan Quick Chat")};
		Component[][] saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		try {
			InterfaceList.components[137] = chatbox;
			AcademyChat.loaded(137);
			assertNull(chatbox[52].ops);
			assertTrue(chatbox[52].hidden);

			// a script opens quick chat: the panel shows over the hidden chat
			chatbox[0].hidden = false;
			chatbox[50].hidden = true;
			AcademyChat.update();
			assertTrue(chatbox[0].hidden);
			assertFalse(chatbox[50].hidden);
		} finally {
			InterfaceList.components = saved;
		}
	}

	private static Component button(String... ops) {
		Component c = new Component();
		c.ops = new JagString[ops.length];
		for (int i = 0; i < ops.length; i++) {
			c.ops[i] = JagString.of(ops[i]);
		}
		return c;
	}

	@Test
	public void anOptionThatIsQuickButNotChatKeepsItsButton() {
		// Daemonheim's Create Gatestone (1170:38) and the ring of kinship's classes (1122): hovering one hid it for good
		for (Component c : new Component[] {button("Cast", "Quick-cast"), button("Switch-to", "Quick-switch")}) {
			assertFalse(AcademyChat.isQuickChatButton(c));
			assertFalse(c.hidden);
		}
		// 530's own ways into quick chat still go: the chat box's buttons, a friend's row, a private message's line
		for (Component c : new Component[] {button("Public Quick Chat", "Clan Quick Chat"), button("Message", "Quick Message"), button("Quick Response")}) {
			assertTrue(AcademyChat.isQuickChatButton(c));
			assertTrue(c.hidden);
		}
	}
}
