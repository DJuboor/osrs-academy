/*
 * Copyright (c) 2018, Morgan Lewis <https://github.com/MESLewis>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.ui.overlay.worldmap;

import com.google.common.base.MoreObjects;
import com.google.common.base.Splitter;
import com.google.common.base.Strings;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.Point;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.ColorUtil;

/**
 * academy: RuneLite's, on both of this client's world maps: OSRS's floating one (rt4.AcademyWorldMap) and 530's own
 * over the full screen, as rt4.WorldMap.academyViewArea and academyToCanvas have them.
 */
@Singleton
public class WorldMapOverlay extends Overlay
{
	private static final String FOCUS_ON = "Focus on";

	private static final Color MENU_TARGET = new Color(255, 144, 64);
	private static final Color TOOLTIP_BACKGROUND = new Color(255, 255, 160);
	private static final Color TOOLTIP_BORDER = Color.BLACK;
	private static final Color TOOLTIP_TEXT = Color.BLACK;
	private static final int TOOLTIP_OFFSET_HEIGHT = 25;
	private static final int TOOLTIP_OFFSET_WIDTH = 5;
	private static final int TOOLTIP_PADDING_HEIGHT = 1;
	private static final int TOOLTIP_PADDING_WIDTH = 2;
	private static final int TOOLTIP_TEXT_OFFSET_HEIGHT = -2;

	private static final Splitter TOOLTIP_SPLITTER = Splitter.on("<br>").trimResults().omitEmptyStrings();

	private final WorldMapPointManager worldMapPointManager;
	private final Client client;

	private WorldMapPoint hoveredPoint;

	@Inject
	private WorldMapOverlay(
		Client client,
		WorldMapPointManager worldMapPointManager)
	{
		this.client = client;
		this.worldMapPointManager = worldMapPointManager;
		setPosition(OverlayPosition.DYNAMIC);
		setPriority(PRIORITY_HIGHEST);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	/** academy: RuneLite adds its row from the map's own timer; here with the plugins' other rows. */
	@Subscribe
	public void onClientTick(ClientTick event)
	{
		WorldMapPoint worldPoint = hoveredPoint;
		if (client.isMenuOpen() || worldPoint == null || rt4.WorldMap.academyViewArea() == null)
		{
			return;
		}

		client.createMenuEntry(-1)
			.setTarget(ColorUtil.wrapWithColorTag(worldPoint.getName(), MENU_TARGET))
			.setOption(FOCUS_ON)
			.setType(MenuAction.RUNELITE)
			.onClick(m ->
			{
				WorldPoint to = MoreObjects.firstNonNull(worldPoint.getTarget(), worldPoint.getWorldPoint());
				rt4.AcademyWorldMap.focus(to.getX(), to.getY(), to.getPlane());
			});
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		hoveredPoint = null;

		final List<WorldMapPoint> points = worldMapPointManager.getWorldMapPoints();

		if (points.isEmpty())
		{
			return null;
		}

		final Rectangle worldMapRectangle = rt4.WorldMap.academyViewArea();
		if (worldMapRectangle == null)
		{
			return null;
		}

		final Shape clip = graphics.getClip();
		final List<Rectangle> mapViewAreas = getWorldMapClipAreas(worldMapRectangle);

		final Point mouse = client.getMouseCanvasPosition();
		final Point mousePos = mapViewAreas.stream().anyMatch(r -> r.contains(mouse.getX(), mouse.getY())) ? mouse : null;

		WorldMapPoint tooltipPoint = null;

		for (WorldMapPoint worldPoint : points)
		{
			BufferedImage image = worldPoint.getImage();
			WorldPoint point = worldPoint.getWorldPoint();

			if (image != null && point != null)
			{
				Point drawPoint = mapWorldPointToGraphicsPoint(point);
				if (drawPoint == null)
				{
					continue;
				}

				if (worldPoint.isSnapToEdge())
				{
					// Get a smaller rect for edge-snapped icons so they display correctly at the edge
					final Rectangle snappedRect = new Rectangle(worldMapRectangle);
					snappedRect.grow(-image.getWidth() / 2, -image.getHeight() / 2);

					final Rectangle unsnappedRect = new Rectangle(snappedRect);
					if (worldPoint.getImagePoint() != null)
					{
						int dx = worldPoint.getImagePoint().getX() - (image.getWidth() / 2);
						int dy = worldPoint.getImagePoint().getY() - (image.getHeight() / 2);
						unsnappedRect.translate(dx, dy);
					}
					// Make the unsnap rect slightly smaller so a smaller snapped image doesn't cause a freak out
					if (worldPoint.isCurrentlyEdgeSnapped())
					{
						unsnappedRect.grow(-image.getWidth() / 2, -image.getHeight() / 2);
					}

					if (unsnappedRect.contains(drawPoint.getX(), drawPoint.getY()))
					{
						if (worldPoint.isCurrentlyEdgeSnapped())
						{
							worldPoint.setCurrentlyEdgeSnapped(false);
							worldPoint.onEdgeUnsnap();
						}
					}
					else
					{
						worldPoint.onEdge(direction(unsnappedRect, drawPoint));
						if (!worldPoint.isCurrentlyEdgeSnapped())
						{
							worldPoint.setCurrentlyEdgeSnapped(true);
							worldPoint.onEdgeSnap();
						}
						drawPoint = clipToRectangle(drawPoint, snappedRect);
					}
					image = worldPoint.getImage(); // academy: the one for where it is now, not next frame
				}

				int drawX = drawPoint.getX();
				int drawY = drawPoint.getY();

				if (worldPoint.getImagePoint() == null)
				{
					drawX -= image.getWidth() / 2;
					drawY -= image.getHeight() / 2;
				}
				else
				{
					drawX -= worldPoint.getImagePoint().getX();
					drawY -= worldPoint.getImagePoint().getY();
				}

				Rectangle clickbox = new Rectangle(drawX, drawY, image.getWidth(), image.getHeight());
				if (!clickbox.intersects(worldMapRectangle))
				{
					continue;
				}
				for (Rectangle area : mapViewAreas)
				{
					if (clickbox.intersects(area))
					{
						graphics.setClip(area);
						graphics.drawImage(image, drawX, drawY, null);
					}
				}
				if (mousePos != null && clickbox.contains(mousePos.getX(), mousePos.getY()))
				{
					if (!Strings.isNullOrEmpty(worldPoint.getTooltip()))
					{
						tooltipPoint = worldPoint;
					}

					if (worldPoint.isJumpOnClick())
					{
						assert worldPoint.getName() != null;
						hoveredPoint = worldPoint;
					}
				}
			}
		}

		if (tooltipPoint != null)
		{
			graphics.setClip(worldMapRectangle);
			rt4.AcademyWorldMap.pluginTooltip();
			drawTooltip(graphics, tooltipPoint, worldMapRectangle);
		}

		graphics.setClip(clip);
		return null;
	}

	/**
	 * Get the screen coordinates for a WorldPoint on the world map
	 *
	 * @param worldPoint WorldPoint to get screen coordinates of
	 * @return Point of screen coordinates of the center of the world point
	 */
	public Point mapWorldPointToGraphicsPoint(WorldPoint worldPoint)
	{
		java.awt.Point p = rt4.WorldMap.academyToCanvas(worldPoint.getX(), worldPoint.getY(), worldPoint.getPlane());
		return p == null ? null : new Point(p.x, p.y);
	}

	/**
	 * Gets the clip areas which exclude the area of widgets which overlay the world map.
	 *
	 * academy: RuneLite's one Area with them cut out, as rectangles that do not overlap: the phone and the browser
	 * clip to rectangles alone.
	 *
	 * @param baseRectangle The base area to clip from
	 */
	public static List<Rectangle> getWorldMapClipAreas(Rectangle baseRectangle)
	{
		return without(baseRectangle, rt4.AcademyWorldMap.covers());
	}

	static List<Rectangle> without(Rectangle baseRectangle, List<Rectangle> covers)
	{
		List<Rectangle> areas = List.of(baseRectangle);
		for (Rectangle cover : covers)
		{
			List<Rectangle> left = new ArrayList<>();
			for (Rectangle r : areas)
			{
				Rectangle c = r.intersection(cover);
				if (c.isEmpty())
				{
					left.add(r);
					continue;
				}
				int bottom = c.y + c.height, right = c.x + c.width;
				Rectangle[] around = {
					new Rectangle(r.x, r.y, r.width, c.y - r.y),
					new Rectangle(r.x, bottom, r.width, r.y + r.height - bottom),
					new Rectangle(r.x, c.y, c.x - r.x, c.height),
					new Rectangle(right, c.y, r.x + r.width - right, c.height)};
				for (Rectangle a : around)
				{
					if (!a.isEmpty())
					{
						left.add(a);
					}
				}
			}
			areas = left;
		}
		return areas;
	}

	private void drawTooltip(Graphics2D graphics, WorldMapPoint worldPoint, Rectangle map)
	{
		// academy: by the pointer for one at the edge, whose own tile is off the view
		Point drawPoint = worldPoint.isCurrentlyEdgeSnapped() ? client.getMouseCanvasPosition() : mapWorldPointToGraphicsPoint(worldPoint.getWorldPoint());
		List<String> rows = TOOLTIP_SPLITTER.splitToList(worldPoint.getTooltip());
		if (rows.isEmpty() || drawPoint == null)
		{
			return;
		}

		graphics.setFont(FontManager.getRunescapeFont());
		FontMetrics fm = graphics.getFontMetrics();
		int width = rows.stream().map(fm::stringWidth).max(Integer::compareTo).get();
		int height = fm.getHeight();

		// academy: kept whole within the map, which is a small window here
		int x = drawPoint.getX() + TOOLTIP_OFFSET_WIDTH;
		int y = drawPoint.getY() + TOOLTIP_OFFSET_HEIGHT;
		int tall = height * rows.size() + TOOLTIP_PADDING_HEIGHT * 2;
		x = Math.max(map.x + TOOLTIP_PADDING_WIDTH, Math.min(x, map.x + map.width - width - TOOLTIP_PADDING_WIDTH - 1));
		if (y + tall > map.y + map.height)
		{
			y = Math.max(map.y + TOOLTIP_PADDING_HEIGHT, drawPoint.getY() - tall - 9);
		}

		Rectangle tooltipRect = new Rectangle(x - TOOLTIP_PADDING_WIDTH, y - TOOLTIP_PADDING_HEIGHT, width + TOOLTIP_PADDING_WIDTH * 2, tall);
		graphics.setColor(TOOLTIP_BACKGROUND);
		graphics.fillRect((int) tooltipRect.getX(), (int) tooltipRect.getY(), (int) tooltipRect.getWidth(), (int) tooltipRect.getHeight());

		graphics.setColor(TOOLTIP_BORDER);
		graphics.drawRect((int) tooltipRect.getX(), (int) tooltipRect.getY(), (int) tooltipRect.getWidth(), (int) tooltipRect.getHeight());

		graphics.setColor(TOOLTIP_TEXT);
		for (int i = 0; i < rows.size(); i++)
		{
			graphics.drawString(rows.get(i), x, y + TOOLTIP_TEXT_OFFSET_HEIGHT + (i + 1) * height);
		}
	}

	/** academy: which side of the view a point is off: 0 to 7 by 45 degrees, clockwise from east. */
	private static int direction(Rectangle area, Point p)
	{
		boolean left = p.getX() < area.getMinX(), right = p.getX() >= area.getMaxX();
		boolean above = p.getY() < area.getMinY(), below = p.getY() >= area.getMaxY();
		if (left)
		{
			return above ? 5 : below ? 3 : 4;
		}
		if (right)
		{
			return above ? 7 : below ? 1 : 0;
		}
		return above ? 6 : 2;
	}

	private Point clipToRectangle(Point drawPoint, Rectangle mapDisplayRectangle)
	{
		int clippedX = (int) Math.max(mapDisplayRectangle.getMinX(), Math.min(mapDisplayRectangle.getMaxX(), drawPoint.getX()));
		int clippedY = (int) Math.max(mapDisplayRectangle.getMinY(), Math.min(mapDisplayRectangle.getMaxY(), drawPoint.getY()));
		return new Point(clippedX, clippedY);
	}
}
