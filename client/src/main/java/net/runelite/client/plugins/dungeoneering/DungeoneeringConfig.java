package net.runelite.client.plugins.dungeoneering;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

/** academy: the marks on a floor's resources, with the Fishing plugin's options and defaults for its spots. */
@ConfigGroup("dungeoneering")
public interface DungeoneeringConfig extends Config
{
	@ConfigItem(
		position = 0,
		keyName = "showResourceTiles",
		name = "Display resource tiles",
		description = "Highlight the tiles of a floor's rocks, trees, plants and fishing spots, and dot them on the minimap."
	)
	default boolean showResourceTiles()
	{
		return true;
	}

	@ConfigItem(
		position = 1,
		keyName = "showResourceIcons",
		name = "Display resource icons",
		description = "Show what a floor's rocks, trees, plants and fishing spots give, as an icon over each."
	)
	default boolean showResourceIcons()
	{
		return true;
	}

	@ConfigItem(
		position = 2,
		keyName = "showResourceNames",
		name = "Display resource names",
		description = "Show the name of what a floor's rocks, trees, plants and fishing spots give over each."
	)
	default boolean showResourceNames()
	{
		return false;
	}

	@Alpha
	@ConfigItem(
		position = 3,
		keyName = "resourceColor",
		name = "Resource color",
		description = "Color of the tiles, names and minimap dots."
	)
	default Color resourceColor()
	{
		return Color.CYAN;
	}
}
