package net.runelite.client.plugins.bugreport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;
import rt4.AcademyTestSteps;

public class TestNotesPanelTest
{
	private final AcademyTestSteps steps = new AcademyTestSteps(241, "Bank buttons", Arrays.asList("Open the bank", "Deposit inventory", "Deposit worn items"));
	private final int[] sent = new int[1];
	private final TestNotesPanel panel = new TestNotesPanel(() -> steps, (step, result) -> steps.mark(step, result, true), () -> sent[0]++, () -> { }, () -> { });

	/** The panel shows the step the box chose: its chip selected, its text, its note; another chip switches to its step. */
	@Test
	public void theChosenStepsChipShowsItsNoteAndAChipSwitches()
	{
		steps.mark(0, AcademyTestSteps.PASS, false);
		steps.mark(2, AcademyTestSteps.FAIL, false);
		steps.setNote(2, "It kept the staff.");
		panel.refresh();
		assertEquals(3, panel.chipButtons.size());
		assertTrue(panel.chipButtons.get(2).isSelected());
		assertFalse(panel.chipButtons.get(0).isSelected());
		assertEquals("It kept the staff.", panel.note.getText());
		assertTrue(panel.step.getText().contains("3. Deposit worn items"));
		assertEquals("1", panel.chipButtons.get(0).getText());
		assertEquals(TestNotesPanel.MARKS[AcademyTestSteps.PASS], panel.chipButtons.get(0).getIcon());
		assertEquals(TestNotesPanel.MARKS[AcademyTestSteps.FAIL], panel.chipButtons.get(2).getIcon());
		assertEquals(TestNotesPanel.MARKS[AcademyTestSteps.NONE], panel.chipButtons.get(1).getIcon());
		// a nit on step 2 from the box while the panel is open: only the chip switches
		assertEquals(AcademyTestSteps.Panel.SWITCH, steps.mark(1, AcademyTestSteps.NIT, true));
		panel.refresh();
		assertTrue(panel.chipButtons.get(1).isSelected());
		assertEquals("", panel.note.getText());
		panel.chipButtons.get(2).doClick();
		assertEquals(2, steps.chosen());
		assertEquals("It kept the staff.", panel.note.getText());
	}

	/** A note typed is the chosen step's; Submit is on once every step has a result, and sends once. */
	@Test
	public void aTypedNoteIsTheChosenStepsAndSubmitWaitsForEveryStep()
	{
		steps.mark(1, AcademyTestSteps.NIT, false);
		panel.refresh();
		panel.note.setText("The count flickers.");
		assertEquals("The count flickers.", steps.note(1));
		assertFalse(panel.submit.isEnabled());
		panel.results[1].doClick(); // the chosen step (2) set to a tick from the panel
		assertEquals(AcademyTestSteps.PASS, steps.result(1));
		steps.mark(0, AcademyTestSteps.PASS, true);
		steps.mark(2, AcademyTestSteps.PASS, true);
		panel.refresh();
		assertTrue(panel.submit.isEnabled());
		panel.submit.doClick();
		assertEquals(1, sent[0]);
	}
}
