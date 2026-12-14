package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The skill tooltip's two lines from the XP tracker: the skill's XP an hour and the time to the next level. */
public class AcademySkillHoverTest {
	@Test
	public void saysXpAnHourAndTheTimeToTheNextLevel() {
		String[][] lines = AcademySkillHover.lines(24_600, 10_307);
		assertArrayEquals(new String[] {"Xp/hour:", "24,600"}, lines[0]);
		assertArrayEquals(new String[] {"Level in:", "26 min"}, lines[1]);
	}

	@Test
	public void saysHoursPastAnHourAndNothingWithoutARate() {
		assertEquals("2 hr 5 min", AcademySkillHover.lines(1_000, 2_074)[1][1]);
		assertEquals("1 min", AcademySkillHover.lines(60_000, 10)[1][1]);
		assertEquals("no XP this session: the game's tooltip as it is", 0, AcademySkillHover.lines(0, 500).length);
	}
}
