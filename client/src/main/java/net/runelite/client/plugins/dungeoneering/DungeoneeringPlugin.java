package net.runelite.client.plugins.dungeoneering;

import javax.inject.Inject;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: Daemonheim's floors. The party's keys are a movable overlay (DungeonKeysOverlay) in place of the world's
 * box (rt4.AcademyDungeonKeys), which stood at the screen's top left under the phone's buttons and could not be moved
 * (a player asked for it in the look of the plugins' panels). Off, the world's
 * box shows again.
 */
@PluginDescriptor(
	name = "Dungeoneering",
	description = "The party's keys on a Daemonheim floor, as a box you can move",
	tags = {"daemonheim", "keys", "minigame"}
)
public class DungeoneeringPlugin extends Plugin
{
	@Inject
	private OverlayManager overlayManager;

	@Inject
	private DungeonKeysOverlay keysOverlay;

	@Override
	protected void startUp()
	{
		overlayManager.add(keysOverlay);
		rt4.AcademyDungeonKeys.panel = true;
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(keysOverlay);
		rt4.AcademyDungeonKeys.panel = false;
	}
}
