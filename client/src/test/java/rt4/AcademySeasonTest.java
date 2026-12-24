package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

/** The login screen's holiday event: the world list's bits, the line, and the title's art for each. */
public class AcademySeasonTest {
	@After
	public void back() {
		AcademySeason.season = AcademySeason.NONE;
		AcademySeason.background(null);
	}

	/** Bits 20-21, apart from the world's number above them and the hopper's bits below. */
	@Test
	public void aWorldSaysWhichEventIsOn() {
		int number = 6 << AcademyHop.NUMBER_SHIFT, rest = number | AcademyHop.FLAG_SAME_LOGIN | AcademyHop.FLAG_SAME_ACCOUNTS | AcademyHop.FLAG_MEMBERS;
		for (int season = 0; season < 4; season++) {
			AcademyHop.HopWorld w = new AcademyHop.HopWorld(6, rest | season << AcademyHop.SEASON_SHIFT, "Express", "", "h");
			assertEquals(season, w.season());
			assertEquals(6, w.number);
			assertTrue(w.sameAccounts() && !w.questing() && !w.unlisted());
		}
	}

	@Test
	public void theLineNamesTheEventAndIsGoneWithIt() {
		AcademySeason.season = AcademySeason.CHRISTMAS;
		assertEquals("The Christmas event is on now!", AcademySeason.line());
		AcademySeason.season = AcademySeason.NONE;
		assertNull(AcademySeason.line());
	}

	/** Each event's background and fire shapes are in title/, and the normal ones come back after it. */
	@Test
	public void eachEventHasItsArtAndTheNormalOneComesBack() {
		SoftwareSprite normal = new SoftwareSprite(1, 1);
		for (int season : new int[]{AcademySeason.HALLOWEEN, AcademySeason.CHRISTMAS, AcademySeason.EASTER}) {
			AcademySeason.season = season;
			SoftwareSprite art = AcademySeason.background(normal);
			assertTrue("its own background", art != normal && art.width > 700 && art.height > 500);
			assertNotNull(AcademyFlames.shapes);
			for (SoftwareIndexedSprite s : AcademyFlames.shapes) {
				int set = 0;
				for (byte p : s.pixels) {
					set += p;
				}
				assertTrue("a shape, not a blank or a full square: " + set, set > 500 && set < 96 * 96 * 9 / 10);
			}
		}
		AcademySeason.season = AcademySeason.NONE;
		assertSame(normal, AcademySeason.background(normal));
		assertNull(AcademyFlames.shapes);
	}
}
