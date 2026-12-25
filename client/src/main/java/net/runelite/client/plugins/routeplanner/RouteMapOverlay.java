package net.runelite.client.plugins.routeplanner;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Path2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.plugins.aispectator.AiSpectatorView;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.worldmap.WorldMapOverlay;

/** The route on the minimap, and as a line on the world map with a dot where it ends. */
class RouteMapOverlay extends Overlay
{
	private static final int MINIMAP_REACH = 16 * 128;
	private static final Color EDGE = new Color(0, 0, 0, 190);

	private final Client client;
	private final RoutePlannerPlugin plugin;

	@Inject
	RouteMapOverlay(Client client, RoutePlannerPlugin plugin)
	{
		this.client = client;
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		RoutePlannerPlugin.Route r = plugin.route();
		if (r == null)
		{
			return null;
		}
		Rectangle map = rt4.WorldMap.academyViewArea();
		if (map != null)
		{
			world(g, r, map);
			if (!rt4.AcademyWorldMap.open) // the full-screen map covers the minimap
			{
				return null;
			}
		}
		g.setColor(RouteSceneOverlay.LINE);
		for (int[] d : AiSpectatorView.dots(r.path, client.getBaseX(), client.getBaseY(), client.getPlane(), 128, Constants.SCENE_SIZE, RouteSceneOverlay.here(client)))
		{
			Point p = Perspective.localToMinimap(client, new LocalPoint(d[0], d[1]), MINIMAP_REACH);
			if (p != null)
			{
				g.fillRect(p.getX() - 1, p.getY() - 1, 2, 2);
			}
		}
		return null;
	}

	private void world(Graphics2D g, RoutePlannerPlugin.Route r, Rectangle map)
	{
		Path2D line = new Path2D.Double();
		boolean open = false;
		for (int[] c : r.path)
		{
			java.awt.Point p = rt4.WorldMap.academyToCanvas(c[0], c[1], c[2]);
			if (p == null) // a dungeon's tiles, on another map
			{
				open = false;
				continue;
			}
			if (open && c[3] == 0)
			{
				line.lineTo(p.x, p.y);
			}
			else
			{
				line.moveTo(p.x, p.y);
			}
			open = true;
		}
		Shape clip = g.getClip();
		Object smooth = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		java.awt.Point end = rt4.WorldMap.academyToCanvas(r.dest[0], r.dest[1], r.dest[2]);
		for (Rectangle area : WorldMapOverlay.getWorldMapClipAreas(map))
		{
			g.setClip(area);
			draw(g, line, end);
		}
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, smooth == null ? RenderingHints.VALUE_ANTIALIAS_DEFAULT : smooth);
		g.setClip(clip);
	}

	private static void draw(Graphics2D g, Shape line, java.awt.Point end)
	{
		g.setColor(EDGE);
		g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(line);
		g.setColor(RouteSceneOverlay.LINE);
		g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(line);
		if (end != null)
		{
			g.setColor(EDGE);
			g.fillOval(end.x - 6, end.y - 6, 12, 12);
			g.setColor(RouteSceneOverlay.LINE);
			g.fillOval(end.x - 4, end.y - 4, 8, 8);
		}
	}
}
