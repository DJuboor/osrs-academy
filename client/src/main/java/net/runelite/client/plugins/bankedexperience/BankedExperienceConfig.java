package net.runelite.client.plugins.bankedexperience;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(BankedExperienceConfig.GROUP)
public interface BankedExperienceConfig extends Config
{
	String GROUP = "bankedexperience";

	@ConfigItem(
		keyName = "limitToCurrentLevel",
		name = "Respect level requirements",
		description = "Toggles whether the exp calculation will limit to your current skill level",
		position = 1
	)
	default boolean limitToCurrentLevel()
	{
		return true;
	}
}
