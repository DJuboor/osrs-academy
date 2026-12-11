package net.runelite.client.plugins.droptable;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup("droptable")
public interface DropTableConfig extends Config
{
	@ConfigItem(
		keyName = "menuOption",
		name = "Drops menu option",
		description = "Adds 'Drops' to the right-click menu of NPCs that can be attacked, showing their drops in the panel.",
		position = 1
	)
	default boolean menuOption()
	{
		return true;
	}
}
