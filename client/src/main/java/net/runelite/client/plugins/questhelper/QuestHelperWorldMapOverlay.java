package net.runelite.client.plugins.questhelper;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.ImageUtil;

/**
 * academy: Quest Helper's world map point (QuestHelperWorldMapPoint, drawn as RuneLite's WorldMapOverlay draws a
 * point that snaps to the edge): on the open world map, the clue arrow marker with the quest icon in it, its tip on
 * the step's tile; while the tile is off the map's view, Quest Helper's arrow at the edge pointing towards it.
 */
class QuestHelperWorldMapOverlay extends Overlay
{
	private final QuestHelperPlugin plugin;
	private final BufferedImage marker;
	private final BufferedImage[] arrows = new BufferedImage[8]; // by 45 degrees, clockwise from east

	@Inject
	private QuestHelperWorldMapOverlay(QuestHelperPlugin plugin)
	{
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		BufferedImage background = ImageUtil.loadImageResource(getClass(), "clue_arrow.png");
		BufferedImage icon = ImageUtil.loadImageResource(getClass(), "quest_tab_icon.png");
		marker = new BufferedImage(background.getWidth(), background.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics g = marker.getGraphics();
		g.drawImage(background, 0, 0, null);
		int buffer = Math.max(background.getWidth() / 2 - icon.getWidth() / 2, 0);
		g.drawImage(icon, buffer, buffer, null);
		g.dispose();
		for (int i = 0; i < 8; i++)
		{
			arrows[i] = ImageUtil.loadImageResource(getClass(), i == 0 ? "quest_step_arrow.png" : "quest_step_arrow_" + i * 45 + ".png");
		}
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!plugin.config().showWorldMapPoint())
		{
			return null;
		}
		Rectangle area = rt4.WorldMap.academyViewArea();
		WorldPoint at = QuestHelperPlugin.point(plugin.target());
		java.awt.Point p = area == null || at == null ? null : rt4.WorldMap.academyToCanvas(at.getX(), at.getY());
		if (p == null)
		{
			return null;
		}
		Shape clip = graphics.getClip();
		graphics.setClip(area);
		// the marker's tip (its bottom centre) on the tile while the whole marker fits in the view
		Rectangle unsnapped = new Rectangle(area);
		unsnapped.grow(-marker.getWidth() / 2, -marker.getHeight() / 2);
		unsnapped.translate(0, marker.getHeight() / 2);
		if (unsnapped.contains(p))
		{
			graphics.drawImage(marker, p.x - marker.getWidth() / 2, p.y - marker.getHeight(), null);
		}
		else
		{
			BufferedImage arrow = arrows[direction(unsnapped, p)];
			Rectangle snapped = new Rectangle(area);
			snapped.grow(-arrow.getWidth() / 2, -arrow.getHeight() / 2);
			int x = Math.max(snapped.x, Math.min(p.x, snapped.x + snapped.width));
			int y = Math.max(snapped.y, Math.min(p.y, snapped.y + snapped.height));
			graphics.drawImage(arrow, x - arrow.getWidth() / 2, y - arrow.getHeight() / 2, null);
		}
		graphics.setClip(clip);
		return null;
	}

	/** DirectionArrow.renderWorldMapArrow's choice of arrow: which side of the view the tile is off. */
	private static int direction(Rectangle area, java.awt.Point p)
	{
		boolean left = p.x < area.getMinX(), right = p.x > area.getMaxX(), above = p.y < area.getMinY(), below = p.y > area.getMaxY();
		if (left)
		{
			return above ? 5 : below ? 3 : 4;
		}
		if (right)
		{
			return above ? 7 : below ? 1 : 0;
		}
		return above ? 6 : below ? 2 : 0;
	}
}
