package net.runelite.client.plugins.dungeoneering;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** academy: what each of a floor's resources gives, drawn as the Fishing plugin draws its spots (FishingSpotOverlay). */
class DungeonResourceOverlay extends Overlay
{
	private final DungeoneeringPlugin plugin;
	private final DungeoneeringConfig config;
	private final Client client;
	private final ItemManager itemManager;
	private final Map<Integer, BufferedImage> images = new HashMap<>();

	@Inject
	private DungeonResourceOverlay(DungeoneeringPlugin plugin, DungeoneeringConfig config, Client client, ItemManager itemManager)
	{
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		this.plugin = plugin;
		this.config = config;
		this.client = client;
		this.itemManager = itemManager;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		Color color = config.resourceColor().darker();
		for (TileObject object : plugin.getResources())
		{
			int item = DungeonResource.itemOf(object.getId());
			int height = DungeonResource.of(object.getId()).getHeight();

			if (config.showResourceTiles())
			{
				Polygon poly = object.getCanvasTilePoly();
				if (poly != null)
				{
					OverlayUtil.renderPolygon(graphics, poly, color);
				}
			}

			if (config.showResourceIcons())
			{
				BufferedImage image = images.computeIfAbsent(item, i -> itemManager.getImage(i, 1, false));
				Point location = image == null ? null
					: Perspective.getCanvasImageLocation(client, object.getLocalLocation(), image, height);
				if (location != null)
				{
					OverlayUtil.renderImageLocation(graphics, location, image);
				}
			}

			if (config.showResourceNames())
			{
				String name = itemManager.getItemComposition(item).getName();
				Point location = Perspective.getCanvasTextLocation(client, graphics, object.getLocalLocation(), name, height + 40);
				if (location != null)
				{
					OverlayUtil.renderTextLocation(graphics, location, name, color);
				}
			}
		}
		return null;
	}
}
