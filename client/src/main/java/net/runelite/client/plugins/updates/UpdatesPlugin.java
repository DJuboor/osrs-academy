package net.runelite.client.plugins.updates;

import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;

/**
 * What the last updates changed: a button pinned at the bottom of the side bar above the bug report's, and its list.
 * It never says anything by itself.
 */
@PluginDescriptor(
	name = "Updates",
	description = "The last 20 updates in the side panel, with those since you last logged in marked",
	tags = {"updates", "changes", "news", "patch", "notes", "panel"}
)
public class UpdatesPlugin extends Plugin
{
	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private Client client;

	private NavigationButton navButton;

	@Override
	protected void startUp()
	{
		navButton = NavigationButton.builder()
			.tooltip("Updates")
			.icon(ImageUtil.loadImageResource(getClass(), "nav_button.png"))
			.priority(-1) // above Report a bug, which is 0
			.panel(new UpdatesPanel(this::read))
			.pinned(true)
			.build();
		clientToolbar.addNavigation(navButton);
		rt4.AcademyPhonePlugins.panel(this, new UpdatesPhone(this::read));
	}

	private List<UpdateList.Update> read() throws java.io.IOException
	{
		Player self = client.getLocalPlayer();
		return UpdateList.read(self == null ? null : self.getName());
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(navButton);
	}
}
