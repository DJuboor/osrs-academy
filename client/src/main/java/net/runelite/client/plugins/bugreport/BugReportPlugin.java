package net.runelite.client.plugins.bugreport;

import javax.inject.Inject;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import rt4.AcademyBugReport;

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

	private NavigationButton navButton, featureButton;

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
	}

	@Override
	protected void shutDown()
	{
		AcademyBugReport.panel = null;
		clientToolbar.removeNavigation(navButton);
		clientToolbar.removeNavigation(featureButton);
	}
}
