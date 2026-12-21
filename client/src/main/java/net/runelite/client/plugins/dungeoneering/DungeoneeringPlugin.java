package net.runelite.client.plugins.dungeoneering;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.events.ClientTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/**
 * academy: Daemonheim's floors. The party's keys are a movable overlay (DungeonKeysOverlay) in place of the world's
 * box (rt4.AcademyDungeonKeys), which stood at the screen's top left under the phone's buttons and could not be moved
 * (a player asked for it in the look of the plugins' panels). Off, the world's
 * box shows again. The party panel's Guide Mode switch says what it does when hovered (rt4.AcademyGuideMode).
 */
@PluginDescriptor(
	name = "Dungeoneering",
	description = "The party's keys on a Daemonheim floor, as a box you can move, and what the party panel's guide mode does",
	tags = {"daemonheim", "keys", "minigame"}
)
public class DungeoneeringPlugin extends Plugin
{
	@Inject
	private OverlayManager overlayManager;

	@Inject
	private DungeonKeysOverlay keysOverlay;

	@Inject
	private Client client;

	@Inject
	private TooltipManager tooltipManager;

	/** Once a frame while no menu is open. */
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		Point mouse = client.getMouseCanvasPosition();
		if (rt4.AcademyGuideMode.hovered(mouse.getX(), mouse.getY()))
		{
			tooltipManager.add(new Tooltip(rt4.AcademyGuideMode.ABOUT));
		}
	}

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
