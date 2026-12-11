package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyFamiliarTest {
	private static void menu(int component, String verb) {
		String[] ops = {"Examine", verb + "X", verb + "All", verb + "10", verb + "5", verb + "1"}; // the last is the left click
		MiniMenu.size = ops.length;
		for (int i = 0; i < ops.length; i++) {
			MiniMenu.ops[i] = JagString.of(ops[i]);
			MiniMenu.opBases[i] = JagString.of("Logs");
			MiniMenu.intArgs1[i] = 3;
			MiniMenu.intArgs2[i] = component << 16 | 27;
		}
	}

	@Test
	public void theChosenQuantityIsTheLeftClickOnBothSides() {
		int academy = VarpDomain.varp[3430], qty = VarpDomain.varp[3432];
		try {
			VarpDomain.varp[3430] = 8; // the world handles the pane
			VarpDomain.varp[3432] = 4; // All
			menu(AcademyFamiliar.BOB, "Withdraw-");
			AcademyFamiliar.swapQuantity();
			assertEquals("Withdraw-All", MiniMenu.ops[MiniMenu.size - 1].toString());
			VarpDomain.varp[3432] = 2; // 10
			menu(AcademyFamiliar.SIDE, "Store-");
			AcademyFamiliar.swapQuantity();
			assertEquals("Store-10", MiniMenu.ops[MiniMenu.size - 1].toString());
			Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = true; // Shift: All, or one with All chosen
			menu(AcademyFamiliar.SIDE, "Store-");
			AcademyFamiliar.swapQuantity();
			assertEquals("Store-All", MiniMenu.ops[MiniMenu.size - 1].toString());
			VarpDomain.varp[3432] = 4;
			menu(AcademyFamiliar.BOB, "Withdraw-");
			AcademyMenu.promote(2); // Withdraw-All on top, as the chosen quantity left it
			AcademyFamiliar.swapQuantity();
			assertEquals("Withdraw-1", MiniMenu.ops[MiniMenu.size - 1].toString());
			Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = false;
			VarpDomain.varp[3430] = 0; // a world without the pane keeps 530's left click
			menu(AcademyFamiliar.BOB, "Withdraw-");
			AcademyFamiliar.swapQuantity();
			assertEquals("Withdraw-1", MiniMenu.ops[MiniMenu.size - 1].toString());
		} finally {
			VarpDomain.varp[3430] = academy;
			VarpDomain.varp[3432] = qty;
			Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = false;
			MiniMenu.size = 0;
		}
	}

	@Test
	public void theGridHasTheBanksEightCellsToARowForTheBeastsRoom() {
		assertEquals(4, AcademyFamiliar.rows(30)); // a pack yak
		assertEquals(2, AcademyFamiliar.rows(12)); // a spirit terrorbird
		assertEquals(1, AcademyFamiliar.rows(3)); // a thorny snail
		assertEquals(AcademyFamiliar.height(4, true) - 2 * 36, AcademyFamiliar.height(2, true));
		assertEquals(AcademyFamiliar.height(4, true) - 44, AcademyFamiliar.height(4, false)); // the scroll store and seed box: no strip
	}
}
