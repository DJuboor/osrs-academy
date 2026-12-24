package net.runelite.client.plugins.zulrah;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** The helper's tiles on the ground: filled for now, dashed for next, the prayer to use over each. */
class ZulrahTiles extends Overlay
{
	private static final Color GREEN = new Color(80, 230, 80), RED = new Color(255, 80, 60), BLUE = new Color(90, 170, 255);
	private static final BasicStroke NOW = new BasicStroke(2), NEXT = new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{6, 5}, 0);
	private static final int OVER_HEAD = 290, ON_TILE = 60; // local units: clear of a player standing there and their own overhead

	private final ZulrahHelperPlugin plugin;

	ZulrahTiles(ZulrahHelperPlugin plugin)
	{
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		setPriority(PRIORITY_MED);
	}

	@Override public Dimension render(Graphics2D g)
	{
		Client client = plugin.client();
		Player self = client.getLocalPlayer();
		for (ZulrahHelperPlugin.Mark m : plugin.marks())
		{
			LocalPoint at = LocalPoint.fromWorld(client, m.tile);
			Polygon poly = at == null ? null : Perspective.getCanvasTilePoly(client, at);
			if (poly == null) continue;
			Color c = m.npc == 8720 ? GREEN : m.npc == 8721 ? RED : BLUE;
			OverlayUtil.renderPolygon(g, poly, c, m.now ? new Color(c.getRed(), c.getGreen(), c.getBlue(), 90) : new Color(0, 0, 0, 40), m.now ? NOW : NEXT);
			if (m.label != null)
			{
				Point text = Perspective.getCanvasTextLocation(client, g, at, m.label, 0);
				if (text != null) OverlayUtil.renderTextLocation(g, text, m.label, c);
			}
			BufferedImage icon = plugin.icon(m.prayer);
			Point p = icon == null ? null : Perspective.getCanvasImageLocation(client, at, icon, self != null && m.tile.equals(self.getWorldLocation()) ? OVER_HEAD : ON_TILE);
			if (p != null) OverlayUtil.renderImageLocation(g, p, icon);
		}
		return null;
	}
}
