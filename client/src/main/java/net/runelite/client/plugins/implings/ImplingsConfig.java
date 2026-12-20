package net.runelite.client.plugins.implings;

import net.runelite.client.config.*;

@ConfigGroup("implings")
public interface ImplingsConfig extends Config
{
	@ConfigItem(keyName = "rare", name = "Rare only", description = "Show only Magpie, Ninja, Pirate and Dragon implings")
	default boolean rare() { return false; }

	@ConfigItem(keyName = "catchable", name = "Within Hunter level", description = "Hide implings above your boosted Hunter level")
	default boolean catchable() { return false; }
}
