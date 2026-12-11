package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class AcademySpecOrbTest {
	@Test
	public void emptyPartShrinksWithEnergyAsTheHitpointsOrbs() {
		assertEquals(31, AcademySpecOrb.emptyHeight(0));
		assertEquals(16, AcademySpecOrb.emptyHeight(500));
		assertEquals(1, AcademySpecOrb.emptyHeight(990));
		assertEquals(0, AcademySpecOrb.emptyHeight(1000));
		assertEquals(0xFF0000, AcademySpecOrb.colour(25));
		assertEquals(0xFF981F, AcademySpecOrb.colour(50));
		assertEquals(0xFFFF00, AcademySpecOrb.colour(75));
		assertEquals(0x00FF00, AcademySpecOrb.colour(100));
	}

	@Test
	public void specButtonOnlyWhileTheWorldShowsTheBar() {
		// the whip's tab (93): the bar's layer at 10, its button at 8, hidden until the world shows it
		Component[] whip = new Component[11];
		whip[10] = new Component();
		whip[10].type = 0;
		whip[10].hidden = true;
		whip[8] = new Component();
		whip[8].buttonType = 1;
		whip[8].overlayer = 93 << 16 | 10;
		whip[8].option = JagString.of("Use <col=00ff00>Special Attack");
		whip[2] = new Component();
		whip[2].buttonType = 5;
		whip[2].option = JagString.of("Flick");

		assertNull(AcademySpecOrb.specButton(whip));
		whip[10].hidden = false;
		assertSame(whip[8], AcademySpecOrb.specButton(whip));
		assertNull(AcademySpecOrb.specButton(null));
	}
}
