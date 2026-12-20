package net.runelite.client.plugins.playeralarm;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup("playeralarm")
public interface PlayerAlarmConfig extends Config
{
	@ConfigItem(keyName = "wild", name = "Wilderness only", description = "Only warn when the Wilderness level is visible")
	default boolean wildernessOnly()
	{
		return true;
	}

	@Range(min = 1, max = 15)
	@ConfigItem(keyName = "radius", name = "Alert radius", description = "Tiles from you, on your floor")
	default int radius()
	{
		return 10;
	}

	@ConfigItem(keyName = "skulled", name = "Skulled only", description = "Ignore players without a skull")
	default boolean skulled()
	{
		return false;
	}
}
