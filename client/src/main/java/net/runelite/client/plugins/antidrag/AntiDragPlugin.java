package net.runelite.client.plugins.antidrag;

import javax.inject.Inject;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@PluginDescriptor(name = "Anti Drag", description = "Hold a little longer to drag items during gear switches",
	tags = {"inventory", "switches", "delay"}, enabledByDefault = false)
public class AntiDragPlugin extends Plugin
{
	@Inject private AntiDragConfig config;
	private static volatile int ticks = 5;

	/** Both the drag preview and the release check use this threshold. */
	public static int delay()
	{
		return ticks;
	}

	@Override
	protected void startUp()
	{
		ticks = Math.max(5, Math.min(50, config.delay()));
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if ("antidrag".equals(event.getGroup()))
		{
			startUp();
		}
	}

	@Override
	protected void shutDown()
	{
		ticks = 5;
	}
}
