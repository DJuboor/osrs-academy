package net.runelite.client.plugins.bugreport;

import javax.inject.Inject;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import javax.swing.SwingUtilities;
import rt4.AcademyBugReport;
import rt4.AcademyRuneLite;
import rt4.AcademyTests;

/**
 * Report a bug from a side panel: its button pinned at the bottom of the side bar, apart from the plugins' stacked
 * icons; the player types what went wrong and presses Submit. The report goes to the world as the Report a bug key's
 * always has (AcademyBugReport: the screen, the client's state, this login's session key); the key and "::bug" open the
 * panel.
 */
@PluginDescriptor(
	name = "Bug Report",
	description = "Report a bug or request a feature: say it in the side panel and submit it, with the game's screen",
	tags = {"bug", "report", "issue", "feedback", "feature", "request", "panel"}
)
public class BugReportPlugin extends Plugin
{
	@Inject
	private ClientToolbar clientToolbar;

	private NavigationButton navButton, featureButton, notesButton;

	@Override
	protected void startUp()
	{
		BugReportPanel panel = new BugReportPanel("Report a bug", BugReportPanel.BUG_HINT, AcademyBugReport.TEXT_MAX,
			(text, done) -> AcademyBugReport.submit(AcademyBugReport.BUG, text, done), AcademyBugReport::panelOpened);
		navButton = NavigationButton.builder()
			.tooltip("Report a bug")
			.icon(ImageUtil.loadImageResource(getClass(), "nav_button.png"))
			.priority(0)
			.panel(panel)
			.pinned(true)
			.build();
		clientToolbar.addNavigation(navButton);
		// a feature request: the same panel and report under its own button, tagged for the world
		BugReportPanel feature = new BugReportPanel("Request a feature",
			"Say what you would like added or changed, and why. " + BugReportPanel.CARRIES,
			AcademyBugReport.TEXT_MAX, (text, done) -> AcademyBugReport.submit(AcademyBugReport.FEATURE, text, done), AcademyBugReport::panelOpened);
		featureButton = NavigationButton.builder()
			.tooltip("Request a feature")
			.icon(ImageUtil.loadImageResource(getClass(), "feature_button.png"))
			.priority(1)
			.panel(feature)
			.pinned(true)
			.build();
		clientToolbar.addNavigation(featureButton);
		NavigationButton button = navButton;
		AcademyBugReport.panel = () -> clientToolbar.openPanel(button);
		// Beta's Test notes (AcademyTests): the step chips and a note each; the test box's nit or cross opens it at that step
		TestNotesPanel notes = new TestNotesPanel(() -> AcademyTests.active, (step, result) -> AcademyRuneLite.clientThreadLater(() -> AcademyTests.mark(step, result)),
			() -> AcademyRuneLite.clientThreadLater(AcademyTests::submit), () -> AcademyTests.notesShown = true, () -> AcademyTests.notesShown = false);
		notesButton = NavigationButton.builder()
			.tooltip("Test notes")
			.icon(ImageUtil.loadImageResource(getClass(), "notes_button.png"))
			.priority(2)
			.panel(notes)
			.pinned(true)
			.build();
		NavigationButton notesNav = notesButton;
		// on Beta only: the button comes when the world answers as Beta and goes at a login elsewhere
		AcademyTests.betaChanged = on -> SwingUtilities.invokeLater(() -> notesShown(notesNav, on));
		notesShown(notesNav, AcademyTests.onBeta);
		AcademyTests.notesChanged = notes::refresh;
		AcademyTests.notesOpen = step -> SwingUtilities.invokeLater(() ->
		{
			notes.refresh();
			if (!AcademyTests.notesShown)
			{
				clientToolbar.openPanel(notesNav);
			}
		});
		// the phone has no sidebar: Test notes are rows of its plugin sheet, which a nit or a cross opens
		rt4.AcademyPhonePlugins.panel(this, new TestNotesPhone());
		if (rt4.AcademyPhone.on)
		{
			AcademyTests.notesOpen = step ->
			{
				if (rt4.AcademyPhoneSheet.open != rt4.AcademyPhoneSheet.PLUGINS)
				{
					rt4.AcademyPhonePlugins.show(this);
				}
			};
		}
	}

	private boolean notesAdded;

	/** The Test notes button in the side bar, or not. */
	void notesShown(NavigationButton button, boolean on)
	{
		if (on && !notesAdded)
		{
			clientToolbar.addNavigation(button);
		}
		else if (!on && notesAdded)
		{
			clientToolbar.removeNavigation(button);
		}
		notesAdded = on;
	}

	@Override
	protected void shutDown()
	{
		AcademyBugReport.panel = null;
		AcademyTests.notesOpen = null;
		AcademyTests.notesChanged = null;
		AcademyTests.betaChanged = null;
		clientToolbar.removeNavigation(navButton);
		clientToolbar.removeNavigation(featureButton);
		notesShown(notesButton, false);
	}
}
