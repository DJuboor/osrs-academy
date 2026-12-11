package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyFairyRingTest {
	@Test
	public void logEntriesAreTheCodesInOrder() {
		// the world writes AIQ's place into 735:15, DLR's into 76 (FairyRingInterface's childIds)
		assertEquals("AIP", AcademyFairyRing.code(14));
		assertEquals("AIQ", AcademyFairyRing.code(15));
		assertEquals("AJQ", AcademyFairyRing.code(19));
		assertEquals("BIP", AcademyFairyRing.code(30));
		assertEquals("DLR", AcademyFairyRing.code(76));
		assertEquals("DLS", AcademyFairyRing.code(77));
	}

	@Test
	public void keptRowsStackFromTheTop() {
		int[] y = AcademyFairyRing.stack(new int[] {34, 22, 34, 46}, new boolean[] {false, true, false, true});
		assertArrayEquals(new int[] {-1, 0, -1, 22, 68}, y);
	}

	@Test
	public void lastDestinationShowsTheWorldsCode() {
		// the server's FairyRingLastDestination: 1 + left + 4 * middle + 16 * right; BKS is B=1, K=2, S=3
		assertEquals(null, AcademyFairyRing.lastCode(0));
		assertEquals("BKS", AcademyFairyRing.lastCode(1 + 1 + 4 * 2 + 16 * 3));
		assertEquals("AIP", AcademyFairyRing.lastCode(1));
		VarpDomain.varp[AcademyFairyRing.LAST_VARP] = 0;
		assertEquals(null, AcademyFairyRing.locOp(JagString.of("Last-destination")));
		assertEquals("Use", AcademyFairyRing.locOp(JagString.of("Use")).toString());
		VarpDomain.varp[AcademyFairyRing.LAST_VARP] = 1 + 1 + 4 * 2 + 16 * 3;
		assertEquals("Last-destination (BKS)", AcademyFairyRing.locOp(JagString.of("Last-destination")).toString());
		VarpDomain.varp[AcademyFairyRing.LAST_VARP] = 0;
	}
}
