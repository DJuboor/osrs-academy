package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class AcademyTestStepsTest {
	private AcademyTestSteps steps() {
		return new AcademyTestSteps(241, "Bank buttons", Arrays.asList("Open the bank", "Deposit inventory", "Deposit worn items", "Wield the staff"));
	}

	@Test
	public void theOutcomeFollowsFromTheSteps() {
		AcademyTestSteps s = steps();
		s.mark(0, AcademyTestSteps.PASS, false);
		assertNull("not every step has a result yet", s.outcome());
		assertFalse(s.complete());
		for (int i = 1; i < 4; i++) {
			s.mark(i, AcademyTestSteps.PASS, false);
		}
		assertEquals("pass", s.outcome());
		s.mark(2, AcademyTestSteps.NIT, true);
		assertEquals("nit", s.outcome());
		s.mark(3, AcademyTestSteps.FAIL, true);
		assertEquals("any fail is a fail, whatever the nits", "fail", s.outcome());
		s.mark(3, AcademyTestSteps.PASS, true);
		assertEquals("nit", s.outcome());
	}

	@Test
	public void aNitOrAFailOpensThePanelAtThatStepWhenItIsShut() {
		AcademyTestSteps s = steps();
		assertEquals(AcademyTestSteps.Panel.OPEN, s.mark(2, AcademyTestSteps.FAIL, false));
		assertEquals(2, s.chosen());
		assertEquals(AcademyTestSteps.Panel.OPEN, s.mark(1, AcademyTestSteps.NIT, false));
		assertEquals(1, s.chosen());
	}

	@Test
	public void anOpenPanelOnlySwitchesToTheStepsChip() {
		AcademyTestSteps s = steps();
		s.mark(2, AcademyTestSteps.FAIL, false);
		assertEquals(AcademyTestSteps.Panel.SWITCH, s.mark(0, AcademyTestSteps.NIT, true));
		assertEquals(0, s.chosen());
		// a pass leaves the panel and its chip where they are
		assertEquals(AcademyTestSteps.Panel.NOTHING, s.mark(3, AcademyTestSteps.PASS, true));
		assertEquals(0, s.chosen());
	}

	@Test
	public void submitSendsEveryStepsResultAndNoteCapped() {
		AcademyTestSteps s = steps();
		for (int i = 0; i < 4; i++) {
			s.mark(i, AcademyTestSteps.PASS, false);
		}
		s.mark(2, AcademyTestSteps.FAIL, false);
		s.setNote(2, "It kept the staff of fire.");
		char[] big = new char[5000];
		Arrays.fill(big, 'x');
		s.setNote(1, new String(big));
		assertEquals(AcademyTestSteps.NOTE_MAX, s.note(1).length());
		assertEquals("fail", s.body().get(2).get("result"));
		assertEquals("It kept the staff of fire.", s.body().get(2).get("note"));
		assertEquals("pass", s.body().get(0).get("result"));
		assertTrue(s.body().get(0).get("note").toString().isEmpty());
	}
}
