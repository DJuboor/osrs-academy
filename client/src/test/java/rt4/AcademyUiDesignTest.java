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
