package net.runelite.client.plugins.bugreport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import javax.swing.SwingUtilities;
import org.junit.Test;

public class BugReportPanelTest
{
	/** The box holds a report's length at most; Submit sends what it holds, and a sent report empties it. */
	@Test
	public void submitSendsTheBoxAndASentReportEmptiesIt() throws Exception
	{
		String[] sent = new String[1];
		BugReportPanel panel = new BugReportPanel(5, (text, done) ->
		{
			sent[0] = text;
			done.accept(true, "Sent as report 7. Thank you!");
		}, () -> { });
		assertFalse("nothing to send yet", panel.submit.isEnabled());
		panel.text.setText("the door does nothing");
		assertEquals("the d", panel.text.getText());
		panel.submit.doClick();
		SwingUtilities.invokeAndWait(() -> { });
		assertEquals("the d", sent[0]);
		assertEquals("", panel.text.getText());
		assertTrue(panel.status.getText().contains("Sent as report 7"));
	}

	/** A feature request's panel is the same box under its own heading. */
	@Test
	public void theFeaturePanelSendsItsOwnText() throws Exception
	{
		String[] sent = new String[1];
		BugReportPanel panel = new BugReportPanel("Request a feature", "Say what you would like.", 4000, (text, done) ->
		{
			sent[0] = text;
			done.accept(true, "Sent as report 8. Thank you!");
		}, () -> { });
		String wish = new String(new char[1200]).replace('\0', 'w');
		panel.text.setText(wish);
		assertEquals("a long request fits", 1200, panel.text.getText().length());
		panel.submit.doClick();
		SwingUtilities.invokeAndWait(() -> { });
		assertEquals(wish, sent[0]);
	}

	/** A report the world did not take keeps its text, to send again. */
	@Test
	public void aFailedReportKeepsItsText() throws Exception
	{
		BugReportPanel panel = new BugReportPanel(500, (text, done) -> done.accept(false, "Bug report not sent: the world could not be reached"), () -> { });
		panel.text.setText("stuck at the gate");
		panel.submit.doClick();
		SwingUtilities.invokeAndWait(() -> { });
		assertEquals("stuck at the gate", panel.text.getText());
		assertTrue(panel.status.getText().contains("could not be reached"));
		assertTrue("Submit again", panel.submit.isEnabled());
	}
}
