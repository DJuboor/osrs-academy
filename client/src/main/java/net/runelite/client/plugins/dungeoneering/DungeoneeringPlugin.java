package net.runelite.client.plugins.dungeoneering;

import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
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
 * A floor's rocks, trees, textiles and fishing spots show what they give, as the Fishing plugin's spots do outside
 * (DungeonResourceOverlay), until they are spent.
 */
@PluginDescriptor(
	name = "Dungeoneering",
	description = "The party's keys on a Daemonheim floor, as a box you can move, what its resources give, and what the party panel's guide mode does",
	tags = {"daemonheim", "fishing", "keys", "minigame", "mining", "resources", "woodcutting"}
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

	@Inject
	private DungeoneeringConfig config;

	@Inject
	private DungeonResourceOverlay resourceOverlay;

	@Inject
	private DungeonResourceMinimapOverlay resourceMinimapOverlay;

	/** The floor's resources in the scene, as of the last tick; none off a floor. */
	@Getter(AccessLevel.PACKAGE)
	private final List<TileObject> resources = new ArrayList<>();

	@Subscribe
	public void onGameTick(GameTick event)
	{
		resources.clear();
		if (!rt4.AcademyDungeonKeys.onFloor())
		{
			return;
		}
		for (TileObject object : client.getTileObjects())
		{
			if (DungeonResource.of(object.getId()) != null)
			{
				resources.add(object);
			}
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			resources.clear();
		}
	}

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
		overlayManager.add(resourceOverlay);
		overlayManager.add(resourceMinimapOverlay);
		rt4.AcademyDungeonKeys.panel = true;
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(keysOverlay);
		overlayManager.remove(resourceOverlay);
		overlayManager.remove(resourceMinimapOverlay);
		resources.clear();
		rt4.AcademyDungeonKeys.panel = false;
	}
}
