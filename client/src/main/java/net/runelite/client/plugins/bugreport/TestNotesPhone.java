package net.runelite.client.plugins.bugreport;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import rt4.AcademyPhonePanel;
import rt4.AcademyRuneLite;
import rt4.AcademyTestSteps;
import rt4.AcademyTests;

/**
 * Beta's Test notes in the phone's form (rt4.AcademyPhonePanel; the phone has no sidebar): the test set up as rows of the
 * plugin sheet, each step with its result (a tap moves it on: pass, nit, fail) and a row for its note, then Submit. The
 * test box's nit or cross opens the sheet here (BugReportPlugin), as it opens the side panel on the desktop.
 */
final class TestNotesPhone implements AcademyPhonePanel
{
	private static final Color PASS = new Color(0x4C, 0xC1, 0x5C), NIT = new Color(0xFF, 0xD2, 0x4A), FAIL = new Color(0xE6, 0x4B, 0x4B);
	private static final Color GREY = new Color(0x9c, 0x94, 0x84);
	private static final String[] RESULTS = {"Tap", "Pass", "Nit", "Fail"};
	private static final Color[] COLOURS = {GREY, PASS, NIT, FAIL};

	@Override
	public String name()
	{
		return "Test notes";
	}

	@Override
	public List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		AcademyTestSteps s = AcademyTests.active;
		if (s == null)
		{
			out.add(new Row("No test is set up").note("On Beta, open the Tests window (::tests) and Set up one").colour(GREY));
			return out;
		}
		out.add(Row.heading("#" + s.issue + " " + s.title));
		for (int i = 0; i < s.size(); i++)
		{
			int step = i, result = s.result(i);
			out.add(new Row((i + 1) + ". " + s.steps.get(i)).wrapped().right(RESULTS[result], COLOURS[result])
				.tap(() -> AcademyRuneLite.clientThreadLater(() -> AcademyTests.mark(step, result % 3 + 1))));
			String note = s.note(i);
			out.add(new Row("Note").note(note.isEmpty() ? "Tap to say what you saw" : note).colour(GREY)
				.ask("Step " + (i + 1) + "'s note", text -> s.setNote(step, text)));
		}
		String o = s.outcome();
		out.add(new Row("Submit").note(o == null ? "Give every step a result to submit" : "Sends: " + ("fail".equals(o) ? "Failed" : "nit".equals(o) ? "Passed with nits" : "Passed"))
			.colour(o == null ? GREY : null).tap(() -> AcademyRuneLite.clientThreadLater(AcademyTests::submit)));
		return out;
	}
}
