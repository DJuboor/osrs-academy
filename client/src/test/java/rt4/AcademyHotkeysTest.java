package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyHotkeysTest {
	/** A number key bound to a tab answers an open dialogue only: it stays in the queue for the dialogue (AcademyChat) and
	 *  opens no tab (a player's report: picking an option with a number also opened and closed the inventory). */
	@Test
	public void aNumberKeyAnswersAnOpenDialogueNotItsTab() {
		HashTable savedOpen = InterfaceList.openInterfaces;
		Component[][] savedComponents = InterfaceList.components;
		boolean[] savedLoaded = InterfaceList.interfaceLoaded;
		int savedState = client.gameState, savedKey = AcademyHotkeys.keys[3];
		int one = 16; // the client's code for the 1 key
		try {
			InterfaceList.openInterfaces = new HashTable(8);
			InterfaceList.components = new Component[1000][];
			InterfaceList.interfaceLoaded = new boolean[1000];
			ComponentPointer p = new ComponentPointer();
			p.interfaceId = 228; // a two-option dialogue in the chat box's dialogue slot
			p.type = 0;
			InterfaceList.openInterfaces.put(p, 752L << 16 | 12);
			Component option = new Component();
			option.properties = new ServerActiveProperties(1, -1); // a resume-pause button: an option
			InterfaceList.components[228] = new Component[]{option, option};
			InterfaceList.interfaceLoaded[228] = true;
			client.gameState = 30;
			AcademyHotkeys.keys[3] = one; // Inventory on 1
			// Keyboard queues a press as the key with no character, then its typed character with no key
			InterfaceList.keyCodes[0] = one;
			InterfaceList.keyChars[0] = -1;
			InterfaceList.keyCodes[1] = -1;
			InterfaceList.keyChars[1] = '1';
			InterfaceList.keyQueueSize = 2;

			AcademyHotkeys.filterKeys();

			assertEquals("the 1 key's press and its character are left for the dialogue", 2, InterfaceList.keyQueueSize);
			assertEquals(one, InterfaceList.keyCodes[0]);
			assertEquals('1', InterfaceList.keyChars[1]);
		} finally {
			InterfaceList.openInterfaces = savedOpen;
			InterfaceList.components = savedComponents;
			InterfaceList.interfaceLoaded = savedLoaded;
			client.gameState = savedState;
			AcademyHotkeys.keys[3] = savedKey;
			InterfaceList.keyQueueSize = 0;
		}
	}
	/** A number key bound to a tab builds from an open build menu only (a player's report: a number in Construction's
	 *  build menu also opened and closed the tab bound to it). */
	@Test
	public void aNumberKeyBuildsFromAnOpenBuildMenuNotItsTab() {
		HashTable savedOpen = InterfaceList.openInterfaces;
		int savedState = client.gameState, savedKey = AcademyHotkeys.keys[3];
		int one = 16; // the client's code for the 1 key
		try {
			InterfaceList.openInterfaces = new HashTable(8);
			ComponentPointer p = new ComponentPointer();
			p.interfaceId = AcademyBuildMenu.IFACE; // the build menu in the main screen
			p.type = 0;
			InterfaceList.openInterfaces.put(p, 548L << 16 | 11);
			client.gameState = 30;
			AcademyHotkeys.keys[3] = one; // Inventory on 1
			InterfaceList.keyCodes[0] = one;
			InterfaceList.keyChars[0] = -1;
			InterfaceList.keyCodes[1] = -1;
			InterfaceList.keyChars[1] = '1';
			InterfaceList.keyQueueSize = 2;

			AcademyHotkeys.filterKeys();

			assertEquals("the 1 key's press and its character are left for the build menu", 2, InterfaceList.keyQueueSize);
			assertEquals(one, InterfaceList.keyCodes[0]);
		} finally {
			InterfaceList.openInterfaces = savedOpen;
			client.gameState = savedState;
			AcademyHotkeys.keys[3] = savedKey;
			InterfaceList.keyQueueSize = 0;
		}
	}
	/** A tab's key closes the toolbelt's panel, which is open as the inventory's tab (a player's report: it stayed up when
	 *  the inventory's key closed the inventory). */
	@Test
	public void aTabKeyClosesTheToolbelt() {
		HashTable savedOpen = InterfaceList.openInterfaces;
		Component[][] savedComponents = InterfaceList.components;
		int savedState = client.gameState, savedKey = AcademyHotkeys.keys[3], savedTop = InterfaceList.topLevelInterface;
		Runnable savedCloser = AcademyToolbelt.closer;
		int[] closed = {0};
		try {
			InterfaceList.openInterfaces = new HashTable(8);
			InterfaceList.components = new Component[1000][];
			ComponentPointer p = new ComponentPointer();
			p.interfaceId = AcademyToolbelt.PANEL; // the toolbelt in the single tab's place
			p.type = 0;
			InterfaceList.openInterfaces.put(p, 746L << 16 | 76);
			Component inventory = new Component();
			inventory.id = 746 << 16 | 44;
			inventory.ops = new JagString[] {JagString.of("Inventory")};
			inventory.properties = new ServerActiveProperties(0, -1); // no op the world hears: the test sends nothing
			InterfaceList.components[746] = new Component[] {inventory};
			InterfaceList.topLevelInterface = 746;
			AcademyToolbelt.closer = () -> closed[0]++;
			client.gameState = 30;
			AcademyHotkeys.keys[3] = 4; // Inventory on F4
			InterfaceList.keyCodes[0] = 4;
			InterfaceList.keyChars[0] = -1;
			InterfaceList.keyQueueSize = 1;

			AcademyHotkeys.filterKeys();

			assertEquals("the key fired", 0, InterfaceList.keyQueueSize);
			assertEquals("the toolbelt closed", 1, closed[0]);
		} finally {
			InterfaceList.openInterfaces = savedOpen;
			InterfaceList.components = savedComponents;
			InterfaceList.topLevelInterface = savedTop;
			AcademyToolbelt.closer = savedCloser;
			client.gameState = savedState;
			AcademyHotkeys.keys[3] = savedKey;
			InterfaceList.keyQueueSize = 0;
		}
	}
}
