package rt4;

import static org.junit.Assert.assertEquals;

import java.awt.Color;
import org.junit.Test;

public class AcademyXpSetupTest {
	@Test
	public void aColourShowsAsItsNearestChoice() {
		assertEquals("unset: the fallback", 0, AcademyXpSetup.colour(null, 0));
		assertEquals("RuneLite's prayer blue", "Blue", AcademyXpSetup.COLOUR_NAMES[AcademyXpSetup.colour(new Color(0x15, 0x80, 0xAD), 0)]);
		assertEquals("Orange", AcademyXpSetup.COLOUR_NAMES[AcademyXpSetup.colour(new Color(0xff9040), 0)]);
	}
}
