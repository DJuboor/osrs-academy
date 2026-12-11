package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyMenuPayFareTest {
	@Test
	public void payFareShowsOnlyAfterPiratesTreasure() {
		JagString payFare = JagString.of("Pay-fare");
		int saved = VarpDomain.varp[71];
		try {
			VarpDomain.varp[71] = 1; // started
			assertFalse(AcademyMenu.npcOpShown(376, payFare));
			assertFalse(AcademyMenu.npcOpShown(380, payFare));
			assertTrue(AcademyMenu.npcOpShown(376, JagString.of("Talk-to")));
			assertTrue(AcademyMenu.npcOpShown(4974, payFare)); // Ardougne's captain needs no quest
			VarpDomain.varp[71] = 4; // done
			assertTrue(AcademyMenu.npcOpShown(376, payFare));
			assertTrue(AcademyMenu.npcOpShown(381, payFare));
		} finally {
			VarpDomain.varp[71] = saved;
		}
	}
}
