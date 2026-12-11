package net.runelite.client.plugins.hiscores;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup("hiscores")
public interface HiscoresConfig extends Config
{
	@ConfigItem(
		keyName = "menuOption",
		name = "Lookup menu option",
		description = "Adds 'Lookup' to other players' right-click menu, opening their hiscores in the panel.",
		position = 1
	)
	default boolean menuOption()
	{
		return true;
	}
}
