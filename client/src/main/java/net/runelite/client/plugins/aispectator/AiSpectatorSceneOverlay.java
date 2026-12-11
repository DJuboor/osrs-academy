package net.runelite.client.plugins.aispectator;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Shape;
import java.awt.Stroke;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/**
 * academy: the AI Spectator in the world: the route's dotted line with a circle at each leg's end, the next
 * transport's name and the destination tile; each click's cross (the game's own, rt4.Cross), its target outlined and
 * its floating label; and the AI's newest line over the character's head.
 */
class AiSpectatorSceneOverlay extends Overlay
{
	/** A dot every this many local units (128 a tile). */
	private static final int SPACING = 40;
	static final long OUTLINE_MS = 1200, LABEL_MS = 1600, OVERHEAD_MS = 5000;
	/** The overhead line's width at most (px): about the game's own longest overhead chat. */
	private static final int OVERHEAD_WIDTH = 480;
	private static final Color SHADOW = new Color(0, 0, 0, 160);
	private static final Color OVERHEAD = new Color(255, 255, 0);

	private final Client client;
	private final AiSpectatorPlugin plugin;
	private final AiSpectatorConfig config;
	/** The clicks being drawn: the click and when it began here (client ms). */
	private final List<Object[]> shown = new ArrayList<>();

	@Inject
	AiSpectatorSceneOverlay(Client client, AiSpectatorPlugin plugin, AiSpectatorConfig config)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		setPriority(PRIORITY_MED);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		AiSpectatorView v = plugin.view();
		if (v == null)
		{
			plugin.arrived.clear();
			shown.clear();
			return null;
		}
		if (config.showPath() && v.route != null)
		{
			route(g, v.route);
		}
		clicks(g);
		if (config.overheadSay())
		{
			overhead(g);
		}
		return null;
	}

	private void route(Graphics2D g, AiSpectatorView.Route r)
	{
		int plane = client.getPlane();
		Color c = config.pathColor();
		for (int[] d : AiSpectatorView.dots(r.path, client.getBaseX(), client.getBaseY(), plane, SPACING, Constants.SCENE_SIZE, here(client)))
		{
			Point p = Perspective.localToCanvas(client, new LocalPoint(d[0], d[1]), plane);
			if (p != null)
			{
				g.setColor(SHADOW);
				g.fillOval(p.getX() - 2, p.getY() - 1, 5, 5);
				g.setColor(c);
				g.fillOval(p.getX() - 2, p.getY() - 2, 4, 4);
			}
		}
		boolean named = false, destCircled = false;
		if (r.stops != null)
		{
			for (AiSpectatorView.Stop s : r.stops)
			{
				LocalPoint lp = s.z == plane ? LocalPoint.fromWorld(client, s.x, s.y) : null;
				if (lp == null || !circle(g, lp, plane, c))
				{
					continue;
				}
				destCircled |= r.dest != null && s.x == r.dest[0] && s.y == r.dest[1] && s.z == r.dest[2];
				// the next crossing on the way is named: a ladder, a door, a teleport
				if (!named && s.label != null && config.transportLabels())
				{
					named = true;
					Point t = Perspective.getCanvasTextLocation(client, g, lp, s.label, 80);
					if (t != null)
					{
						OverlayUtil.renderTextLocation(g, t, s.label, c);
					}
				}
			}
		}
		if (r.dest != null && r.dest[2] == plane)
		{
			LocalPoint lp = LocalPoint.fromWorld(client, r.dest[0], r.dest[1]);
			Polygon poly = lp == null ? null : Perspective.getCanvasTilePoly(client, lp);
			if (poly != null)
			{
				OverlayUtil.renderPolygon(g, poly, config.destinationColor(), config.destinationFill(), new BasicStroke(2f));
			}
			if (lp != null && !destCircled)
			{
				circle(g, lp, plane, c);
			}
		}
	}

	/** A route's circle on the tile at [lp] (a leg's end, the destination), with its shadow; false when off screen. */
	private boolean circle(Graphics2D g, LocalPoint lp, int plane, Color c)
	{
		Point p = Perspective.localToCanvas(client, lp, plane);
		if (p == null)
		{
			return false;
		}
		g.setStroke(new BasicStroke(2f));
		g.setColor(SHADOW);
		g.drawOval(p.getX() - 5, p.getY() - 4, 10, 10);
		g.setColor(c);
		g.drawOval(p.getX() - 5, p.getY() - 5, 10, 10);
		return true;
	}

	/** The character's own place now in local units, as the scene draws it mid-step; null when not in the world. */
	static int[] here(Client client)
	{
		Player me = client.getLocalPlayer();
		LocalPoint lp = me == null ? null : me.getLocalLocation();
		return lp == null ? null : new int[] {lp.getX(), lp.getY()};
	}

	private void clicks(Graphics2D g)
	{
		long now = System.currentTimeMillis();
		for (AiSpectatorView.Action a; (a = plugin.arrived.poll()) != null; )
		{
			shown.add(new Object[] {a, now});
			if (config.showClicks() && !"item".equals(a.kind))
			{
				cross(a);
			}
		}
		Iterator<Object[]> it = shown.iterator();
		while (it.hasNext())
		{
			Object[] s = it.next();
			AiSpectatorView.Action a = (AiSpectatorView.Action) s[0];
			long age = now - (Long) s[1];
			if (age > Math.max(OUTLINE_MS, LABEL_MS))
			{
				it.remove();
				continue;
			}
			LocalPoint lp = a.z == client.getPlane() ? LocalPoint.fromWorld(client, a.x, a.y) : null;
			if ("item".equals(a.kind) || "player".equals(a.kind))
			{
				Player me = client.getLocalPlayer();
				lp = "item".equals(a.kind) && me != null ? me.getLocalLocation() : lp;
			}
			if (lp == null)
			{
				continue;
			}
			Shape hull = "walk".equals(a.kind) || "item".equals(a.kind) ? null : hull(a, lp);
			if (config.showClicks() && age < OUTLINE_MS)
			{
				if (hull != null)
				{
					Color c = config.targetColor();
					int alpha = (int) (c.getAlpha() * (1 - Math.max(0, age - OUTLINE_MS / 2) / (double) (OUTLINE_MS / 2)));
					Stroke was = g.getStroke();
					g.setStroke(new BasicStroke(2f));
					g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, alpha)));
					g.draw(hull);
					g.setStroke(was);
				}
			}
			if (config.clickLabels() && age < LABEL_MS && (!"walk".equals(a.kind) || config.labelWalks()) && a.label != null)
			{
				Font was = g.getFont();
				g.setFont(FontManager.getRunescapeBoldFont());
				// over what was clicked (its outline's top, else the tile), rising a little and fading in its last third
				int rise = (int) (age / 40);
				java.awt.Rectangle top = hull == null ? null : hull.getBounds();
				Point t = top != null ? new Point(top.x + top.width / 2 - g.getFontMetrics().stringWidth(a.label) / 2, top.y - 4 - rise)
					: Perspective.getCanvasTextLocation(client, g, lp, a.label, 60 + rise * 2);
				if (t != null)
				{
					Color c = config.labelColor();
					double left = 1 - Math.max(0, age - LABEL_MS * 2 / 3) / (double) (LABEL_MS / 3);
					OverlayUtil.renderTextLocation(g, t, a.label, new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.max(0, c.getAlpha() * left)));
				}
				g.setFont(was);
			}
		}
	}

	/** The game's own click cross at the target, as a player's click draws it: yellow for a walk, red for the rest. */
	private void cross(AiSpectatorView.Action a)
	{
		if (a.z != client.getPlane())
		{
			return;
		}
		LocalPoint lp = LocalPoint.fromWorld(client, a.x, a.y);
		Point p = lp == null ? null : Perspective.localToCanvas(client, lp, a.z);
		if (p == null)
		{
			return;
		}
		rt4.Cross.x = p.getX();
		rt4.Cross.y = p.getY();
		rt4.Cross.milliseconds = 0;
		rt4.Cross.type = "walk".equals(a.kind) ? 1 : 2;
	}

	/** What was clicked, drawn round: the NPC, the object on its tile, else the tile. */
	private Shape hull(AiSpectatorView.Action a, LocalPoint lp)
	{
		if ("npc".equals(a.kind))
		{
			for (NPC n : client.getNpcs())
			{
				if (n != null && n.getIndex() == a.npc)
				{
					Shape s = n.getConvexHull();
					return s != null ? s : n.getCanvasTilePoly();
				}
			}
		}
		if ("object".equals(a.kind))
		{
			for (TileObject o : client.getTileObjects(lp.getSceneX(), lp.getSceneY()))
			{
				if (o != null && o.getId() == a.id && o.getConvexHull() != null)
				{
					return o.getConvexHull();
				}
			}
		}
		if ("player".equals(a.kind))
		{
			for (Player p : client.getPlayers())
			{
				if (p != null && p.getWorldLocation() != null && p.getWorldLocation().getX() == a.x && p.getWorldLocation().getY() == a.y && p.getConvexHull() != null)
				{
					return p.getConvexHull();
				}
			}
		}
		return Perspective.getCanvasTilePoly(client, lp);
	}

	/** The newest line the AI said, over the character's head for a few seconds, as overhead chat: one line, and none
	 *  while the game shows the character's own overhead chat. */
	private void overhead(Graphics2D g)
	{
		Player me = client.getLocalPlayer();
		if (plugin.overhead == null || me == null || System.currentTimeMillis() - plugin.overheadAt > OVERHEAD_MS)
		{
			return;
		}
		Font was = g.getFont();
		g.setFont(FontManager.getRunescapeBoldFont());
		rt4.Player self = rt4.PlayerList.self;
		String line = AiSpectatorView.overhead(plugin.overhead, self != null && self.chatMessage != null, OVERHEAD_WIDTH, g.getFontMetrics()::stringWidth);
		Point t = line == null ? null : me.getCanvasTextLocation(g, line, me.getLogicalHeight() + 40);
		if (t != null)
		{
			OverlayUtil.renderTextLocation(g, t, line, OVERHEAD);
		}
		g.setFont(was);
	}
}
