package net.runelite.client.plugins.thieving;

import net.runelite.client.config.*;

@ConfigGroup("thieving")
public interface ThievingConfig extends Config
{
	@ConfigItem(keyName = "highlight", name = "Highlight mark", description = "Outline the NPC you pickpocket")
	default boolean highlight() { return true; }

	@ConfigItem(keyName = "hidePlayers", name = "Hide overlapping players", description = "Hide other players standing on your mark")
	default boolean hidePlayers() { return true; }

	@ConfigItem(keyName = "hideSelf", name = "Hide yourself", description = "Hide your model while pickpocketing")
	default boolean hideSelf() { return false; }

	@ConfigItem(keyName = "hideNpcs", name = "Hide other marks", description = "Hide nearby copies of the same NPC while pickpocketing")
	default boolean hideNpcs() { return false; }

	@ConfigItem(keyName = "hideOtherNpcs", name = "Hide other NPCs", description = "While pickpocketing, show only your mark and NPCs in combat. Walking away clears the filter.")
	default boolean hideOtherNpcs() { return false; }
}
