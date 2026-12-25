package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyVarpResetTest {
	@Test
	public void aLogoutClearsTheWorldsOwnValuesPastTheCachesList() {
		int count = VarpTypeList.count;
		VarpTypeList.count = 0;
		try {
			VarpDomain.varp[3989] = VarpDomain.activeVarps[3989] = 7; // the party's: the next login began in the old party
			VarpDomain.reset();
			assertEquals(0, VarpDomain.varp[3989]);
			assertEquals(0, VarpDomain.activeVarps[3989]);
		} finally {
			VarpTypeList.count = count;
		}
	}
}
