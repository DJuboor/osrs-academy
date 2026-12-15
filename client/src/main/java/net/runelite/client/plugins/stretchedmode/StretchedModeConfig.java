package net.runelite.client.plugins.stretchedmode;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

/**
 * academy: RuneLite's Stretched Mode options, under its own keys. "Keep aspect ratio" is not here: this client has
 * only the resizable layout, which is laid out for the smaller size, so the game's shape is always kept.
 */
@ConfigGroup(StretchedModeConfig.GROUP)
public interface StretchedModeConfig extends Config
{
	String GROUP = "stretchedmode";

	@ConfigItem(
		keyName = "scalingFactor",
		name = "Resizable scaling",
		description = "How much larger the game is shown: 50 is one and a half times, 100 is twice. The game is never made smaller than its least size.",
		position = 1
	)
	@Range(min = 0, max = 300)
	@Units(Units.PERCENT)
	default int scalingFactor()
	{
		return 50;
	}

	@ConfigItem(
		keyName = "integerScaling",
		name = "Integer scaling",
		description = "Rounds the enlargement to a whole number (twice, three times), so every game pixel is a whole block of screen pixels: the sharpest picture.",
		position = 2
	)
	default boolean integerScaling()
	{
		return false;
	}

	@ConfigItem(
		keyName = "increasedPerformance",
		name = "Increased performance mode",
		description = "Uses a fast algorithm when stretching (nearest neighbour), lowering quality but increasing performance. Off, the picture is stretched sharp: every pixel crisp, only its edges blended. On, the 3D world is enlarged too (no sharp 3D world).",
		position = 3
	)
	default boolean increasedPerformance()
	{
		return false;
	}

	@ConfigItem(
		keyName = "sharp3d",
		name = "Sharp 3D world",
		description = "Draws the 3D world at your screen's full resolution instead of enlarging it, so it is as sharp as the screen allows; the interface is still enlarged. Takes more CPU: turn it off if the game slows down.",
		position = 4
	)
	default boolean sharp3d()
	{
		return true;
	}
}
