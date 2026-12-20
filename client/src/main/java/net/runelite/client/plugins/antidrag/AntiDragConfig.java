package net.runelite.client.plugins.antidrag;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup("antidrag")
public interface AntiDragConfig extends Config
{
	@Range(min = 5, max = 50)
	@ConfigItem(keyName = "delay", name = "Hold time", description = "Client ticks before an item moves. Each tick is 20 ms.")
	default int delay()
	{
		return 10;
	}
}
