package net.runelite.client.plugins.unlockfps;

import javax.inject.Inject;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import rt4.AcademyFps;

/**
 * academy: Unlock FPS. Off, the game draws at its own 50 frames a second; on, up to the screen's refresh rate, with
 * players, NPCs and the camera moving smoothly between the game's steps. The work is the client's own (rt4.AcademyFps).
 */
@PluginDescriptor(
	name = "Unlock FPS",
	description = "Lets the game draw up to your screen's refresh rate (144, 60, 90...), with movement and the camera smooth between the game's 50 steps a second. Uses more CPU.",
	tags = {"fps", "frame", "rate", "smooth", "refresh", "hz", "144", "performance"},
	enabledByDefault = false
)
public class UnlockFpsPlugin extends Plugin
{
	@Inject
	private UnlockFpsConfig config;

	@Override
	protected void startUp()
	{
		AcademyFps.set(true, config.limit());
	}

	@Override
	protected void shutDown()
	{
		AcademyFps.set(false, 0);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (UnlockFpsConfig.GROUP.equals(e.getGroup()))
		{
			AcademyFps.set(true, config.limit());
		}
	}
}
