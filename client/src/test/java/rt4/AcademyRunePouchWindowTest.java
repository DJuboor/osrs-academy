package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyRunePouchWindowTest {
	@Test
	public void theChosenQuantityIsTheLeftClickOnThePouchAndTheInventory() {
		int qty = VarpDomain.varp[3495];
		try {
			VarpDomain.varp[3495] = 2; // X
			AcademySeedVaultTest.menu(AcademyRunePouchWindow.IFACE << 16 | AcademyRunePouchWindow.SLOT, "Withdraw-", "1", "5", "X", "All");
			AcademyRunePouchWindow.swapQuantity();
			assertEquals("Withdraw-X", MiniMenu.ops[MiniMenu.size - 1].toString());
			VarpDomain.varp[3495] = 3; // All
			AcademySeedVaultTest.menu(AcademyRunePouchWindow.IFACE << 16 | AcademyRunePouchWindow.INV + 27, "Deposit-", "1", "5", "X", "All");
			AcademyRunePouchWindow.swapQuantity();
			assertEquals("Deposit-All", MiniMenu.ops[MiniMenu.size - 1].toString());
		} finally {
			VarpDomain.varp[3495] = qty;
			MiniMenu.size = 0;
		}
	}
}
