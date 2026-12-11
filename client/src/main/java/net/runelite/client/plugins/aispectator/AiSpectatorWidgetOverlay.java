package net.runelite.client.plugins.aispectator;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * academy: the AI Spectator over the interfaces: its route faintly on the minimap with the destination flagged, and
 * the items it gains and loses floating up by the inventory (+N green, -N red, each with its icon).
 */
class AiSpectatorWidgetOverlay extends Overlay
{
	/** The minimap shows about this far (local units). */
	private static final int MINIMAP_REACH = 16 * 128;
	static final long FLOAT_MS = 1800;
	private static final int INVENTORY_COMPONENT = 149 << 16;
	private static final Color GAIN = new Color(0x30ff30), LOSS = new Color(0xff4040), SHADOW = new Color(0, 0, 0, 200);

	private final Client client;
	private final AiSpectatorPlugin plugin;
	private final AiSpectatorConfig config;
	private final ItemManager itemManager;
	private final java.util.Map<Integer, BufferedImage> icons = new java.util.HashMap<>();

	@Inject
	AiSpectatorWidgetOverlay(Client client, AiSpectatorPlugin plugin, AiSpectatorConfig config, ItemManager itemManager)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.itemManager = itemManager;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		AiSpectatorView v = plugin.view();
		if (v == null)
		{
			plugin.floaters.clear();
			return null;
		}
		if (config.showPath() && config.pathOnMinimap() && v.route != null)
		{
			minimap(g, v.route);
		}
		if (config.itemChanges())
		{
			items(g);
		}
		return null;
	}

	private void minimap(Graphics2D g, AiSpectatorView.Route r)
	{
		int plane = client.getPlane();
		Color c = config.pathColor();
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.min(c.getAlpha(), 150))); // faint
		for (int[] d : AiSpectatorView.dots(r.path, client.getBaseX(), client.getBaseY(), plane, 128, Constants.SCENE_SIZE, AiSpectatorSceneOverlay.here(client)))
		{
			Point p = Perspective.localToMinimap(client, new LocalPoint(d[0], d[1]), MINIMAP_REACH);
			if (p != null)
			{
				g.fillRect(p.getX() - 1, p.getY() - 1, 2, 2);
			}
		}
		if (r.dest == null || r.dest[2] != plane)
		{
			return;
		}
		LocalPoint lp = LocalPoint.fromWorld(client, r.dest[0], r.dest[1]);
		Point p = lp == null ? null : Perspective.localToMinimap(client, lp, MINIMAP_REACH);
		if (p != null) // a flag: its pole on the tile, the cloth to its right
		{
			g.setColor(SHADOW);
			g.fillRect(p.getX(), p.getY() - 9, 2, 10);
			g.setColor(config.destinationColor());
			g.fillRect(p.getX() - 1, p.getY() - 10, 1, 11);
			g.fillPolygon(new int[] {p.getX(), p.getX() + 7, p.getX()}, new int[] {p.getY() - 10, p.getY() - 7, p.getY() - 4}, 3);
		}
	}

	/** Each change floats up from the inventory's top left (or the side panel's place, with another tab open) and fades. */
	private void items(Graphics2D g)
	{
		long now = System.currentTimeMillis();
		plugin.floaters.removeIf(f -> now - f[2] > FLOAT_MS);
		if (plugin.floaters.isEmpty())
		{
			return;
		}
		Rectangle inv = client.getComponentBounds(INVENTORY_COMPONENT);
		int x0 = inv != null ? inv.x + 4 : client.getCanvasWidth() - 200, y0 = inv != null ? inv.y + 40 : client.getCanvasHeight() - 280;
		Font was = g.getFont();
		g.setFont(FontManager.getRunescapeBoldFont());
		int row = 0;
		for (long[] f : plugin.floaters)
		{
			long age = now - f[2];
			int y = y0 + row * 34 - (int) (age * 24 / FLOAT_MS);
			float alpha = age < FLOAT_MS * 2 / 3 ? 1f : 1f - (age - FLOAT_MS * 2 / 3f) / (FLOAT_MS / 3f);
			java.awt.Composite composite = g.getComposite();
			g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));
			int id = (int) f[0], n = (int) f[1];
			// made once and kept: an item's picture is drawn into it on the client thread a frame later
			BufferedImage icon = icons.computeIfAbsent(id, i -> itemManager.getImage(i, 1, false));
			if (icon != null)
			{
				g.drawImage(icon, x0, y, null);
			}
			String text = (n > 0 ? "+" : "-") + Math.abs(n);
			g.setColor(SHADOW);
			g.drawString(text, x0 + 39, y + 22);
			g.setColor(n > 0 ? GAIN : LOSS);
			g.drawString(text, x0 + 38, y + 21);
			g.setComposite(composite);
			row++;
		}
		g.setFont(was);
	}
}
