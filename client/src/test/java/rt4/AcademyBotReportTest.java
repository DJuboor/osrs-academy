package rt4;

import org.junit.Test;
import static org.junit.Assert.*;

public class AcademyBotReportTest {
	@Test public void reportsOnlyBotsAndKeepsTheLastThirtyTwoChanges() {
		assertFalse(AcademyBugReport.bot(AcademyNameIcons.HUMAN));
		assertTrue(AcademyBugReport.bot(AcademyNameIcons.RESIDENT));
		AcademyBugReport.Trail trail = new AcademyBugReport.Trail();
		for (int i = 0; i < 50; i++) {
			trail.add("" + i);
			trail.add("" + i);
		}
		assertEquals(32, trail.steps.size());
		assertEquals("18", trail.steps.getFirst());
		assertEquals("49", trail.steps.getLast());
	}
}
