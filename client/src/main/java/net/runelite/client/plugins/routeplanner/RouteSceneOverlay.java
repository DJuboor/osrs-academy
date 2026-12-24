package net.runelite.client.plugins.routeplanner;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.plugins.aispectator.AiSpectatorView;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** The route's dots on the ground, its next door, stairs or teleport by name, and the tile it ends on. */
class RouteSceneOverlay extends Overlay
{
	static final Color LINE = new Color(0, 255, 255);
	private static final Color SHADOW = new Color(0, 0, 0, 160), FILL = new Color(0, 255, 255, 60);
	private static final int SPACING = 48;

	private final Client client;
	private final RoutePlannerPlugin plugin;

	@Inject
	RouteSceneOverlay(Client client, RoutePlannerPlugin plugin)
	{
		this.client = client;
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		setPriority(PRIORITY_MED);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		RoutePlannerPlugin.Route r = plugin.route();
		if (r == null)
		{
			return null;
		}
		int plane = client.getPlane();
		for (int[] d : AiSpectatorView.dots(r.path, client.getBaseX(), client.getBaseY(), plane, SPACING, Constants.SCENE_SIZE, here(client)))
		{
			Point p = Perspective.localToCanvas(client, new LocalPoint(d[0], d[1]), plane);
			if (p != null)
			{
				g.setColor(SHADOW);
				g.fillOval(p.getX() - 2, p.getY() - 1, 6, 6);
				g.setColor(LINE);
				g.fillOval(p.getX() - 2, p.getY() - 2, 5, 5);
			}
		}
		for (RoutePlannerPlugin.Stop s : r.stops)
		{
			if (s.label == null)
			{
				continue;
			}
			LocalPoint lp = s.z == plane ? LocalPoint.fromWorld(client, s.x, s.y) : null;
			Point t = lp == null ? null : Perspective.getCanvasTextLocation(client, g, lp, s.label, 80);
			if (t != null)
			{
				OverlayUtil.renderTextLocation(g, t, s.label, LINE);
			}
			break; // the next one only
		}
		LocalPoint end = r.dest[2] == plane ? LocalPoint.fromWorld(client, r.dest[0], r.dest[1]) : null;
		Polygon tile = end == null ? null : Perspective.getCanvasTilePoly(client, end);
		if (tile != null)
		{
			OverlayUtil.renderPolygon(g, tile, LINE, FILL, new BasicStroke(2));
		}
		return null;
	}

	static int[] here(Client client)
	{
		Player me = client.getLocalPlayer();
		LocalPoint lp = me == null ? null : me.getLocalLocation();
		return lp == null ? null : new int[] {lp.getX(), lp.getY()};
	}
}
