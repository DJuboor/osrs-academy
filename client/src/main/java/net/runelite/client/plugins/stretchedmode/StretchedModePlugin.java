package net.runelite.client.plugins.stretchedmode;

import javax.inject.Inject;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import rt4.AcademyStretch;

/**
 * academy: RuneLite's Stretched Mode: the game laid out smaller than the window and shown enlarged to fill it, for
 * large and high-resolution screens. The work is the client's own (rt4.AcademyStretch); this is its switch and options.
 */
@PluginDescriptor(
	name = "Stretched Mode",
	description = "Stretches the game to fill the window, for comfortable play at high resolutions",
	tags = {"resize", "ui", "interface", "stretch", "scaling", "fixed", "resolution", "4k", "1440p"},
	enabledByDefault = false
)
public class StretchedModePlugin extends Plugin
{
	@Inject
	private StretchedModeConfig config;

	@Override
	protected void startUp()
	{
		update(true);
	}

	@Override
	protected void shutDown()
	{
		update(false);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (StretchedModeConfig.GROUP.equals(e.getGroup()))
		{
			update(true);
		}
	}

	private void update(boolean on)
	{
		AcademyStretch.set(on, config.scalingFactor(), config.integerScaling(), config.increasedPerformance(), config.sharp3d());
	}
}
