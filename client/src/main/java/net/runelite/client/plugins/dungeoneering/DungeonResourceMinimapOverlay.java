package net.runelite.client.plugins.dungeoneering;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** academy: a dot on the minimap for each of a floor's resources, as FishingSpotMinimapOverlay's. */
class DungeonResourceMinimapOverlay extends Overlay
{
	private final DungeoneeringPlugin plugin;
	private final DungeoneeringConfig config;
	private final Client client;

	@Inject
	private DungeonResourceMinimapOverlay(DungeoneeringPlugin plugin, DungeoneeringConfig config, Client client)
	{
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		this.plugin = plugin;
		this.config = config;
		this.client = client;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showResourceTiles())
		{
			return null;
		}
		for (TileObject object : plugin.getResources())
		{
			Point location = Perspective.localToMinimap(client, object.getLocalLocation());
			if (location != null)
			{
				OverlayUtil.renderMinimapLocation(graphics, location, config.resourceColor().darker());
			}
		}
		return null;
	}
}
