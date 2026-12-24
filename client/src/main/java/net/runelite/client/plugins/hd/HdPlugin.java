package net.runelite.client.plugins.hd;

import javax.inject.Inject;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import rt4.AcademyHd;

/**
 * academy: HD, in the place of RuneLite's GPU plugin: the 2009 client's own OpenGL renderer, with its textures, lighting,
 * water, shadows and fog, and the draw distance. The work is the client's own (rt4.AcademyHd).
 */
@PluginDescriptor(
	name = "HD",
	description = "Draws the game on your graphics card in 2009's HD: textured ground, lighting, shadows and water, and a longer draw distance",
	tags = {"gpu", "hd", "opengl", "graphics", "draw", "distance", "view", "fog", "texture", "shadow", "anti", "aliasing", "performance", "117"},
	enabledByDefault = false
)
public class HdPlugin extends Plugin
{
	@Inject
	private HdConfig config;

	@Override
	protected void startUp()
	{
		update(true);
	}

	@Override
	protected void shutDown()
	{
		update(false);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (HdConfig.GROUP.equals(e.getGroup()))
		{
			update(true);
		}
	}

	private void update(boolean on)
	{
		AcademyHd.set(on, config.drawDistance(), config.fog(), config.antiAliasing().ordinal());
	}
}
