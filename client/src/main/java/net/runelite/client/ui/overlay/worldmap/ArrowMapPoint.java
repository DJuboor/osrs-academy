package net.runelite.client.ui.overlay.worldmap;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import net.runelite.api.Point;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.ImageUtil;

/**
 * academy: a place the player is sent to (a clue's, a quest step's, a marker of their own): its marker on the tile, and
 * at the view's edge, while the tile is off it, an arrow that points its way (its own marker whole, without arrows). A click
 * takes the map there.
 */
public class ArrowMapPoint extends WorldMapPoint
{
	private static final BufferedImage BACKGROUND = ImageUtil.loadImageResource(ArrowMapPoint.class, "clue_arrow.png");

	private final BufferedImage marker;
	private final Point markerPoint;
	private final BufferedImage[] arrows;

	/** [arrows] by 45 degrees, clockwise from east; null for none. */
	public ArrowMapPoint(WorldPoint at, String name, BufferedImage marker, Point markerPoint, BufferedImage[] arrows)
	{
		super(at, marker);
		this.marker = marker;
		this.markerPoint = markerPoint;
		this.arrows = arrows;
		setImagePoint(markerPoint);
		setName(name);
		setTooltip(name);
		setSnapToEdge(true);
		setJumpOnClick(true);
	}

	/** RuneLite's marker with [icon] in it, its tip on the tile. */
	public ArrowMapPoint(WorldPoint at, String name, BufferedImage icon, BufferedImage[] arrows)
	{
		this(at, name, marker(icon), new Point(BACKGROUND.getWidth() / 2, BACKGROUND.getHeight()), arrows);
	}

	/** RuneLite's marker (a pin whose tip is its bottom centre) with [icon] in its middle. */
	public static BufferedImage marker(BufferedImage icon)
	{
		BufferedImage out = new BufferedImage(BACKGROUND.getWidth(), BACKGROUND.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics g = out.getGraphics();
		g.drawImage(BACKGROUND, 0, 0, null);
		int side = BACKGROUND.getWidth(); // the pin's square, over its tip
		g.drawImage(icon, (side - icon.getWidth()) / 2, (side - icon.getHeight()) / 2, null);
		g.dispose();
		return out;
	}

	/** A letter for a marker's middle. */
	public static BufferedImage letter(String letter, Color color)
	{
		BufferedImage out = new BufferedImage(18, 18, BufferedImage.TYPE_INT_ARGB);
		Graphics g = out.getGraphics();
		g.setFont(FontManager.getRunescapeBoldFont());
		int x = (18 - g.getFontMetrics().stringWidth(letter)) / 2;
		g.setColor(Color.BLACK);
		g.drawString(letter, x + 1, 15);
		g.setColor(color);
		g.drawString(letter, x, 14);
		g.dispose();
		return out;
	}

	/** The eight arrows from the one pointing [east] and the one pointing [northEast], turned. */
	public static BufferedImage[] arrows(BufferedImage east, BufferedImage northEast)
	{
		BufferedImage[] out = new BufferedImage[8];
		out[0] = east;
		out[7] = northEast;
		for (int i = 2; i < 8; i += 2)
		{
			out[i] = quarter(out[i - 2]);
		}
		for (int i = 1; i < 7; i += 2)
		{
			out[i] = quarter(out[(i + 6) % 8]);
		}
		return out;
	}

	/** A square picture turned 90 degrees clockwise. */
	private static BufferedImage quarter(BufferedImage in)
	{
		int n = in.getWidth();
		BufferedImage out = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++)
		{
			for (int x = 0; x < n; x++)
			{
				out.setRGB(n - 1 - y, x, in.getRGB(x, y));
			}
		}
		return out;
	}

	@Override
	public void onEdge(int direction)
	{
		setImagePoint(null);
		if (arrows != null)
		{
			setImage(arrows[direction]);
		}
	}

	@Override
	public void onEdgeUnsnap()
	{
		setImage(marker);
		setImagePoint(markerPoint);
	}
}
