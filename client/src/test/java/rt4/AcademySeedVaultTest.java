package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class AcademySeedVaultTest {
	@Test
	public void theWorldsCategoriesReadAsNamesAndFirstSlots() {
		List<String> names = new ArrayList<>();
		assertArrayEquals(new int[] {0, 2, 3}, AcademySeedVault.parse("Allotment:0,Herbs:2,Fruit Trees:3", names));
		assertEquals(List.of("Allotment", "Herbs", "Fruit Trees"), names);
		names.clear();
		assertArrayEquals(new int[0], AcademySeedVault.parse("", names));
	}

	@Test
	public void aPressOnTheTitleDragsTheWindowAndOthersDoNot() {
		int w = GameShell.canvasWidth, h = GameShell.canvasHeight;
		try {
			GameShell.canvasWidth = 1000;
			GameShell.canvasHeight = 800;
			AcademySeedVault.offsetX = AcademySeedVault.offsetY = 0;
			int titleX = 100 + AcademySeedVault.X0 + 50, titleY = 100 + AcademySeedVault.Y0 + 10; // the area laid out at 100,100
			press(titleX, titleY);
			press(titleX + 40, titleY + 25);
			assertEquals(40, AcademySeedVault.offsetX);
			assertEquals(25, AcademySeedVault.offsetY);
			release();
			press(titleX + 40, titleY + 25 + 100); // the list, under the moved title
			press(titleX + 140, titleY + 225);
			release();
			assertEquals("a press off the title moves nothing", 40, AcademySeedVault.offsetX);
			assertEquals(25, AcademySeedVault.offsetY);
		} finally {
			GameShell.canvasWidth = w;
			GameShell.canvasHeight = h;
			AcademySeedVault.offsetX = AcademySeedVault.offsetY = 0;
			release();
		}
	}

	@Test
	public void theCornerResizesTheWindowFromItsFirstSizeUpToTheCanvas() {
		int w = GameShell.canvasWidth, h = GameShell.canvasHeight;
		try {
			GameShell.canvasWidth = 1000;
			GameShell.canvasHeight = 800;
			AcademySeedVault.offsetX = AcademySeedVault.offsetY = 0;
			int cornerX = 100 + AcademySeedVault.X0 + AcademySeedVault.W - 3, cornerY = 100 + AcademySeedVault.Y0 + AcademySeedVault.H - 3;
			press(cornerX, cornerY);
			press(cornerX + 130, cornerY + 60);
			assertEquals(AcademySeedVault.W + 130, AcademySeedVault.size.w);
			assertEquals(AcademySeedVault.H + 60, AcademySeedVault.size.h);
			assertEquals("the move offset stays", 0, AcademySeedVault.offsetX);
			assertEquals("two more seeds to a row", 7, AcademySeedVault.columns(329 + 130));
			press(cornerX - 300, cornerY - 300);
			assertEquals("no smaller than the first size", AcademySeedVault.W, AcademySeedVault.size.w);
			assertEquals(AcademySeedVault.H, AcademySeedVault.size.h);
			press(cornerX + 2000, cornerY + 2000);
			assertEquals("no bigger than the canvas", 1000, AcademySeedVault.size.w);
			assertEquals(800, AcademySeedVault.size.h);
			assertEquals(5, AcademySeedVault.columns(329));
		} finally {
			GameShell.canvasWidth = w;
			GameShell.canvasHeight = h;
			release();
			AcademySeedVault.size.w = AcademySeedVault.W;
			AcademySeedVault.size.h = AcademySeedVault.H;
		}
	}

	private static void press(int x, int y) {
		Mouse.pressedButton = 1;
		Mouse.lastMouseX = x;
		Mouse.lastMouseY = y;
		AcademySeedVault.drag(100, 100);
	}

	private static void release() {
		Mouse.pressedButton = 0;
		AcademySeedVault.drag(100, 100);
	}

	@Test
	public void theWindowIsTitledAsTheItem() {
		assertEquals("Seed Box", AcademySeedVault.TITLE);
	}

	@Test
	public void theChosenQuantityIsTheLeftClickOnTheVaultAndTheSidePanel() {
		int qty = VarpDomain.varp[3494];
		try {
			VarpDomain.varp[3494] = 2; // 10
			menu(AcademySeedVault.IFACE << 16 | AcademySeedVault.CELL, "Withdraw-", "1", "5", "10", "X", "All");
			AcademySeedVault.swapQuantity();
			assertEquals("Withdraw-10", MiniMenu.ops[MiniMenu.size - 1].toString());
			VarpDomain.varp[3494] = 4; // All
			menu(AcademySeedVault.SIDE << 16, "Deposit-", "1", "5", "10", "X", "All");
			AcademySeedVault.swapQuantity();
			assertEquals("Deposit-All", MiniMenu.ops[MiniMenu.size - 1].toString());
			menu(AcademySeedVault.SIDE << 16, "Store-", "1", "5", "10", "X", "All"); // the familiar's store keeps its own
			AcademySeedVault.swapQuantity();
			assertEquals("Store-1", MiniMenu.ops[MiniMenu.size - 1].toString());
		} finally {
			VarpDomain.varp[3494] = qty;
			MiniMenu.size = 0;
		}
	}

	/** A component's menu with verb + each amount, the first the left click (the menu's last entry), Examine at the bottom. */
	static void menu(int component, String verb, String... amounts) {
		MiniMenu.size = amounts.length + 1;
		MiniMenu.ops[0] = JagString.of("Examine");
		for (int i = 0; i < amounts.length; i++) {
			MiniMenu.ops[amounts.length - i] = JagString.of(verb + amounts[i]);
		}
		for (int i = 0; i < MiniMenu.size; i++) {
			MiniMenu.opBases[i] = JagString.of("Ranarr seed");
			MiniMenu.intArgs1[i] = 3;
			MiniMenu.intArgs2[i] = component;
		}
	}
}
