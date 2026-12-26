package net.runelite.client.plugins.skillingtask;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.Stroke;
import javax.inject.Inject;
import net.runelite.api.TileObject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.util.ColorUtil;

/** academy: the task's rocks, trees and stalls, marked as Object Markers marks an object (its NPCs are the NpcOverlayService's). */
class SkillingObjectOverlay extends Overlay
{
	private static final Stroke STROKE = new BasicStroke(2);

	private final SkillingSlayerConfig config;
	private final SkillingSlayerPlugin plugin;

	@Inject
	private SkillingObjectOverlay(SkillingSlayerPlugin plugin, SkillingSlayerConfig config)
	{
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setPriority(PRIORITY_LOW);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		for (TileObject object : plugin.getObjects())
		{
			if (config.highlightHull())
			{
				draw(graphics, object.getConvexHull());
			}
			if (config.highlightTile())
			{
				draw(graphics, object.getCanvasTilePoly());
			}
		}
		return null;
	}

	private void draw(Graphics2D graphics, Shape shape)
	{
		if (shape != null)
		{
			Color color = config.getTargetColor();
			OverlayUtil.renderPolygon(graphics, shape, color, ColorUtil.colorWithAlpha(color, color.getAlpha() / 12), STROKE);
		}
	}
}
