package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyMenuPlantTest {
	@Test
	public void plantShowsOnlyFromTheGrandSeedBox() {
		JagString plant = JagString.of("Plant");
		int saved = VarpDomain.varp[AcademyObjIcons.VARP];
		try {
			VarpDomain.varp[AcademyObjIcons.VARP] = 2 << 6 | 7 << 21; // a large seed box; a full toolbelt
			assertFalse(AcademyMenu.locOpShown(plant));
			assertTrue(AcademyMenu.locOpShown(JagString.of("Inspect")));
			VarpDomain.varp[AcademyObjIcons.VARP] = 3 << 6; // grand
			assertTrue(AcademyMenu.locOpShown(plant));
			VarpDomain.varp[AcademyObjIcons.VARP] = 4 << 6; // master's
			assertTrue(AcademyMenu.locOpShown(plant));
		} finally {
			VarpDomain.varp[AcademyObjIcons.VARP] = saved;
		}
	}
}
