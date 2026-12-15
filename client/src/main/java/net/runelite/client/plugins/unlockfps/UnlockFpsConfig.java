package net.runelite.client.plugins.unlockfps;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

/** academy: Unlock FPS's option (rt4.AcademyFps). */
@ConfigGroup(UnlockFpsConfig.GROUP)
public interface UnlockFpsConfig extends Config
{
	String GROUP = "unlockfps";

	@ConfigItem(
		keyName = "limit",
		name = "Frame rate limit",
		description = "The most frames a second the game draws. 0 follows your screen's refresh rate (144 on a 144 Hz screen, 60 on a 60 Hz one).",
		position = 1
	)
	@Range(min = 0, max = 360)
	default int limit()
	{
		return 0;
	}
}
