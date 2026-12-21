package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class AcademyMenuOrderTest {
	private int size, varp;

	@Before
	public void menu() {
		size = MiniMenu.size;
		varp = VarpDomain.varp[AcademyHouseTeleport.VARP];
		MiniMenu.size = 0;
		GameShell.canvasHeight = 800;
	}

	@After
	public void restore() {
		MiniMenu.size = size;
		VarpDomain.varp[AcademyHouseTeleport.VARP] = varp;
		Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = false;
	}

	private static void row(String op, String base, int action, int component) {
		AcademyMenu.addTop(op, JagString.of(base), (short) action);
		MiniMenu.intArgs2[MiniMenu.size - 1] = component;
	}

	/** The rows from the top, one a line. */
	private static String shown() {
		StringBuilder b = new StringBuilder();
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			b.append((MiniMenu.ops[i] + " " + MiniMenu.opBases[i]).trim()).append('\n');
		}
		return b.toString();
	}

	@Test
	public void eachTargetsOptionsThenExaminesSwapsWalkHereAndCancel() {
		// as the sort leaves them: rows under Cancel, options and Examines on both sides of Walk here
		row("Swap left-click", "Goblin", AcademySubmenu.LOW, 0);
		row("Swap shift-click", "Goblin", AcademySubmenu.LOW, 0);
		row("Cancel", "", 1005, 0);
		row("Examine", "Goblin", 1007, 0);
		row("Examine", "Nexus", 1004, 0);
		row("Remove", "Nexus", 1001, 0);
		row("Walk here", "", 60, 0);
		row("Attack", "Goblin", 2000 + 17, 0);
		row("Teleport", "Nexus", 42, 0);
		row("Talk-to", "Goblin", 2, 0);
		AcademyMenu.arrange();
		assertEquals("Talk-to Goblin\nAttack Goblin\nTeleport Nexus\nRemove Nexus\nExamine Goblin\nExamine Nexus\nSwap left-click Goblin\nSwap shift-click Goblin\nWalk here\nCancel\n", shown());
	}

	@Test
	public void lastDestinationStandsUnderTeleportMenuAndNamesItsPlace() {
		VarpDomain.varp[AcademyHouseTeleport.VARP] = 21 | 21 << 8;
		String last = AcademyHouseTeleport.op(42005, 4, JagString.of("Remove")).toString();
		assertEquals("Last-destination (Draynor Manor)", last);
		assertEquals("Last-destination (Edgeville)", AcademyHouseTeleport.op(42042, 4, JagString.of("Remove")).toString());
		assertEquals("Upgrade", AcademyHouseTeleport.op(42005, 3, JagString.of("Upgrade")).toString());
		assertEquals("Remove", AcademyHouseTeleport.op(13641, 4, JagString.of("Remove")).toString());
		row("Cancel", "", 1005, 0);
		row(last, "Portal Nexus", 1001, 0);
		row("Walk here", "", 60, 0);
		row("Configuration", "Portal Nexus", 49, 0);
		row("Teleport Menu", "Portal Nexus", 50, 0);
		row("Teleport", "Portal Nexus", 42, 0);
		AcademyMenu.arrange();
		assertEquals("Teleport Portal Nexus\nTeleport Menu Portal Nexus\nLast-destination (Draynor Manor) Portal Nexus\nConfiguration Portal Nexus\nWalk here\nCancel\n", shown());
		MiniMenu.size = 0;
		row("Cancel", "", 1005, 0);
		row("Teleport", "Portal Nexus", 42, 0);
		row(last, "Portal Nexus", 1001, 0); // swapped to the left click
		AcademyMenu.arrange();
		assertEquals("Last-destination (Draynor Manor) Portal Nexus\nTeleport Portal Nexus\nCancel\n", shown());
		VarpDomain.varp[AcademyHouseTeleport.VARP] = 0;
		assertEquals("Remove", AcademyHouseTeleport.op(42005, 4, JagString.of("Remove")).toString());
	}

	@Test
	public void aSwapToLastDestinationHoldsWhenThePlaceChanges() {
		java.util.Map<String, String> saved = AcademyMenu.swapsCopy();
		try {
			AcademyMenu.swaps().put("portal nexus", AcademyMenu.kept("Last-destination (Varrock)"));
			row("Cancel", "", 1005, 0);
			row("Last-destination (Barrows)", "Portal Nexus", 1001, 0);
			row("Teleport", "Portal Nexus", 42, 0);
			AcademyMenu.swapLeftClick();
			assertEquals("Last-destination (Barrows)", MiniMenu.ops[MiniMenu.size - 1].toString());
		} finally {
			AcademyMenu.swaps().clear();
			AcademyMenu.swaps().putAll(saved);
		}
	}

	@Test
	public void aChosenShiftClickIsOverMarkTile() {
		java.util.Map<String, String> saved = AcademyMenu.swapsCopy();
		try {
			Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = true;
			for (String[] k : new String[][] {{null, "Unmark"}, {"Last-destination", "Last-destination (Barrows)"}, {"Teleport", "Teleport"}}) {
				MiniMenu.size = 0;
				AcademyMenu.swaps().clear();
				if (k[0] != null) {
					AcademyMenu.swaps().put("shift:portal nexus", k[0]);
				}
				row("Cancel", "", 1005, 0);
				row("Last-destination (Barrows)", "Portal Nexus", 1001, 0);
				row("Walk here", "", 60, 0);
				row("Teleport", "Portal Nexus", 42, 0);
				row("Label", "Tile", AcademyRuneLiteClient.ACTION, 0);
				row("Unmark", "Tile", AcademyRuneLiteClient.ACTION, 0);
				AcademyMenu.swapLeftClick();
				assertEquals(k[1], MiniMenu.ops[MiniMenu.size - 1].toString());
			}
		} finally {
			AcademyMenu.swaps().clear();
			AcademyMenu.swaps().putAll(saved);
		}
	}

	@Test
	public void shiftClickBuysOrSellsOneInAnyShop() {
		String[][] rows = {{"Buy 1", "Value"}, {"Sell 1", "Value"}};
		for (int k = 0; k < 2; k++) {
			for (boolean shift : new boolean[] {false, true}) {
				MiniMenu.size = 0;
				int component = (k == 0 ? AcademyMenu.SHOP : AcademyMenu.SHOP_SIDE) << 16;
				row("Cancel", "", 1005, 0);
				row(rows[k][0], "Bronze arrow", 9, component);
				row(rows[k][1], "Bronze arrow", 9, component);
				Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = shift;
				AcademyMenu.swapLeftClick();
				assertEquals(rows[k][shift ? 0 : 1], MiniMenu.ops[MiniMenu.size - 1].toString());
			}
		}
	}
}
