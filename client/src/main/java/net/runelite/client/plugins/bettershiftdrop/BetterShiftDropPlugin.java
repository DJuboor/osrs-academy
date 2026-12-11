package net.runelite.client.plugins.bettershiftdrop;

import net.runelite.api.events.MenuEntryAdded;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import rt4.Cheat;
import rt4.GlobalConfig;
import rt4.Keyboard;

/**
 * academy: 2009scape's Better Shift Drop (bushtail) as a RuneLite plugin. While Shift is held, every row of the menu
 * but Drop and Destroy is deprioritized, so a left click on an item drops it. The client's own shift-click (the second
 * row) is off while this is on.
 */
@PluginDescriptor(
	name = "Shift Drop",
	description = "Hold Shift and left-click an item to drop (or destroy) it",
	tags = {"shift", "drop", "destroy", "inventory"}
)
public class BetterShiftDropPlugin extends Plugin
{
	@Override
	protected void startUp()
	{
		Cheat.shiftClick = false;
	}

	@Override
	protected void shutDown()
	{
		Cheat.shiftClick = GlobalConfig.USE_SHIFT_CLICK;
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		// the keyboard's own Shift: on the phone a held finger stands for Shift (Client.isKeyPressed), and its menu keeps its order
		if (Keyboard.pressedKeys[Keyboard.KEY_SHIFT] && !drops(event.getOption()))
		{
			event.getMenuEntry().setDeprioritized(true);
		}
	}

	/** The rows Shift leaves on top. */
	static boolean drops(String option)
	{
		return option.equalsIgnoreCase("drop") || option.equalsIgnoreCase("destroy");
	}
}
