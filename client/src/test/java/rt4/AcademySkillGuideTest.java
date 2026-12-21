package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AcademySkillGuideTest {
	@Test
	public void onlyTheRowsTheCacheLacksAreAdded() {
		AcademySkillGuide.Row avernic = AcademySkillGuide.row(AcademySkillGuide.DEFENCE, 11, 93);
		assertEquals(70, avernic.level);
		assertEquals(14671, avernic.obj);
		assertNull(AcademySkillGuide.row(AcademySkillGuide.DEFENCE, 11, 92));
		assertEquals(92, AcademySkillGuide.index(AcademySkillGuide.DEFENCE, 11, 92));
		assertEquals(93, AcademySkillGuide.index(AcademySkillGuide.DEFENCE, 11, 94)); // the script's own row, moved down one
		// the cache's Herblore and Mining scripts hold the overload and the dragon pickaxe
		assertFalse(AcademySkillGuide.guide(1002));
		assertFalse(AcademySkillGuide.guide(1016));
	}
}
