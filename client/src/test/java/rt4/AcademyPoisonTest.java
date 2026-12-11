package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyPoisonTest {
	@Test
	public void fillTurnsGreenKeepingItsShading() {
		int g = AcademyPoison.green(0xD83003); // the orb's bright red
		int r = g >> 16 & 0xFF, gr = g >> 8 & 0xFF, b = g & 0xFF;
		assertTrue(gr > 200 && r < 60 && b < 20);
		assertEquals(0xD8, gr); // brightness kept: the shading reads as before
		assertEquals(1, AcademyPoison.green(0x000000)); // never transparent
	}
}
