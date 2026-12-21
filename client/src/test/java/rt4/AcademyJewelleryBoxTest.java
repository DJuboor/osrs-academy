package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyJewelleryBoxTest {
	@Test
	public void piecesAreNamedAsOsrsAndTheirPlacesFitTheirPanel() {
		assertEquals("Ring of<br>duelling", AcademyJewelleryBox.pieceName("Ring of duelling(8)"));
		assertEquals("Amulet of<br>glory", AcademyJewelleryBox.pieceName("Amulet of glory(4)"));
		assertEquals("Ring of<br>wealth", AcademyJewelleryBox.pieceName("Ring of wealth"));
		for (int n = 1; n <= 7; n++) {
			assertTrue(n + " places start inside the panel", AcademyJewelleryBox.lineY(0, n) >= 2);
			assertTrue(n + " places end inside the panel", AcademyJewelleryBox.lineY(n - 1, n) + 14 <= 83);
		}
		assertEquals("OSRS's three places 25 apart", 25, AcademyJewelleryBox.lineY(1, 3) - AcademyJewelleryBox.lineY(0, 3));
	}
}
