package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The skill tooltip's two lines from the XP tracker: the skill's XP an hour and the time to the next level. */
public class AcademySkillHoverTest {
	@Test
	public void saysTheTrackersXpAnHourAndTimeToLevel() {
		String[][] lines = AcademySkillHover.lines(new AcademySkillHover.Rate(24_600, "25:08"), 10_307);
		assertArrayEquals(new String[] {"Xp/hour:", "24,600"}, lines[0]);
		assertArrayEquals(new String[] {"Level in:", "25:08"}, lines[1]);
	}

	@Test
	public void saysNothingWithoutARateAndNoTimeAtTheTopLevel() {
		assertEquals("no XP this session: the game's tooltip as it is", 0, AcademySkillHover.lines(null, 500).length);
		assertEquals("no level left to reach", 1, AcademySkillHover.lines(new AcademySkillHover.Rate(1_000, "10:00"), 0).length);
	}
}
