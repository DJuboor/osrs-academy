package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyUiDesignTest {
	@Test
	public void theCharacterDesignWindowLosesFixedModesBlackBackdrop() {
		// 771: the layer (0), the black box the size of fixed mode's game view (1), the window's frame (2)
		Component[] design = new Component[3];
		for (int i = 0; i < design.length; i++) {
			design[i] = new Component();
		}
		design[1].type = 3;
		design[2].type = 5;
		Component[][] saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		try {
			InterfaceList.components[771] = design;
			AcademyUi.loaded(771);
			assertTrue(design[1].hidden);
			assertFalse(design[2].hidden);
		} finally {
			InterfaceList.components = saved;
		}
	}

	/** The design window tries its choices on the player's own appearance: one the world sends meanwhile doesn't undo them. */
	@Test
	public void anAppearanceFromTheWorldLeavesTheChoicesOnTheCharacterDesignWindow() {
		Player saved = PlayerList.self;
		HashTable open = InterfaceList.openInterfaces;
		InterfaceList.openInterfaces = new HashTable(8);
		try {
			ComponentPointer design = new ComponentPointer();
			design.interfaceId = 771;
			InterfaceList.openInterfaces.put(design, 1);
			Player self = PlayerList.self = new Player();
			self.decodeAppearance(AcademyNameIconsTest.appearance("ardenvale", 0, 0)); // the first one is taken: a new character has none
			self.appearance.setGender(true);
			self.decodeAppearance(AcademyNameIconsTest.appearance("ardenvale", 0, 0));
			assertTrue(self.appearance.gender);
			Player other = new Player();
			other.decodeAppearance(AcademyNameIconsTest.appearance("silver", 0, 0));
			other.appearance.setGender(true);
			other.decodeAppearance(AcademyNameIconsTest.appearance("silver", 0, 0));
			assertFalse(other.appearance.gender);
			design.unlink();
			self.decodeAppearance(AcademyNameIconsTest.appearance("ardenvale", 0, 0));
			assertFalse(self.appearance.gender);
		} finally {
			PlayerList.self = saved;
			InterfaceList.openInterfaces = open;
		}
	}

	/** The parchment takes fixed mode's text: public, clan and private, as the chat line's own script pairs them (cs2 84). */
	@Test
	public void theSolidChatBoxHasFixedModesColours() {
		assertEquals("<col=0000ff>Hello", AcademyUi.chatText(JagString.of("<col=7fa9ff>Hello")).toString());
		assertEquals("<col=800000>Hello", AcademyUi.chatText(JagString.of("<col=ff5256>Hello")).toString());
		assertEquals("<col=800080>Hello", AcademyUi.chatText(JagString.of("<col=ff78d9>Hello")).toString());
	}

	/** A bright message goes dark on the parchment; a tab's "On" under the box keeps its green. */
	@Test
	public void aBrightMessageIsDarkOnTheSolidChatBox() {
		assertEquals("<col=006000>Happy Holidays!", AcademyUi.chatText(JagString.of("<col=66ff33>Happy Holidays!")).toString());
		assertEquals("<col=006000>Hello", AcademyUi.chatText(JagString.of("<col=00ff00>Hello")).toString());
		assertEquals(0x00ff00, AcademyUi.chatColour(0x00ff00));
	}
}
