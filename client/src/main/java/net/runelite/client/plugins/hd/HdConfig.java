package net.runelite.client.plugins.hd;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;
import rt4.AcademyHd;

@ConfigGroup(HdConfig.GROUP)
public interface HdConfig extends Config
{
	String GROUP = "hd";

	enum AntiAliasing
	{
		OFF("Off"),
		MSAA_4("4x"),
		MSAA_8("8x");

		private final String name;

		AntiAliasing(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	@Range(min = 28, max = AcademyHd.MOST)
	@ConfigItem(
		keyName = "drawDistance",
		name = "Draw distance",
		description = "How many tiles away the world is drawn. The loaded map ends 16 to 88 tiles from you, so the most is not reached on every side.",
		position = 1
	)
	default int drawDistance()
	{
		return 56;
	}

	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	@ConfigItem(
		keyName = "fog",
		name = "Fog",
		description = "How far in from the draw distance the fog begins: 100% is the game's own, 0% almost none.",
		position = 2
	)
	default int fog()
	{
		return 100;
	}

	@ConfigItem(
		keyName = "antiAliasing",
		name = "Anti-aliasing",
		description = "Smooths the edges of what is drawn. Takes more of the graphics card.",
		position = 3
	)
	default AntiAliasing antiAliasing()
	{
		return AntiAliasing.MSAA_4;
	}
}
