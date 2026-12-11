/*
 * Copyright (c) 2017, Seth <Sethtroll3@gmail.com>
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
package net.runelite.client.plugins.fishing;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Setter;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.components.ProgressPieComponent;

/**
 * academy: RuneLite's FishingSpotOverlay. The minnow pie is the move timer of any spot seen moving (this world's
 * spots stay at least SPOT_MOVE_MIN and try to move by SPOT_MOVE_MAX); the flying fish, aerial and harpoonfish
 * colours are cut (OSRS only). The icons are kept per spot, as this client's ItemManager does not cache them.
 */
class FishingSpotOverlay extends Overlay
{
	private final FishingPlugin plugin;
	private final FishingConfig config;
	private final Client client;
	private final ItemManager itemManager;
	private final Map<FishingSpot, BufferedImage> fishImages = new EnumMap<>(FishingSpot.class);

	@Setter(AccessLevel.PACKAGE)
	private boolean hidden;

	@Inject
	private FishingSpotOverlay(FishingPlugin plugin, FishingConfig config, Client client, ItemManager itemManager)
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
		if (hidden)
		{
			return null;
		}

		FishingSpot previousSpot = null;
		WorldPoint previousLocation = null;
		for (NPC npc : plugin.getFishingSpots())
		{
			FishingSpot spot = FishingSpot.findSpot(npc.getId());

			if (spot == null)
			{
				continue;
			}

			if (config.onlyCurrentSpot() && plugin.getCurrentSpot() != null && plugin.getCurrentSpot() != spot)
			{
				continue;
			}

			// This relies on the sort order to keep identical npcs on the same tile adjacent to each other
			if (previousSpot == spot && previousLocation.equals(npc.getWorldLocation()))
			{
				continue;
			}

			Color color = config.getOverlayColor();

			if (config.showMoveTimer())
			{
				MovedSpot movedSpot = plugin.getMovedSpots().get(npc.getIndex());
				if (movedSpot != null && movedSpot.getLoc().equals(npc.getWorldLocation()))
				{
					long millisSince = Duration.between(movedSpot.getTime(), Instant.now()).toMillis();
					long millisLeft = FishingPlugin.SPOT_MOVE_MAX.toMillis() - millisSince;
					if (millisSince >= FishingPlugin.SPOT_MOVE_MIN.toMillis())
					{
						color = Color.ORANGE;
					}

					LocalPoint localPoint = npc.getLocalLocation();
					Point location = Perspective.localToCanvas(client, localPoint, client.getPlane());

					if (location != null && millisLeft > 0)
					{
						ProgressPieComponent pie = new ProgressPieComponent();
						pie.setDiameter(PIE_DIAMETER); // academy: the size iconAbovePie clears
						pie.setFill(color);
						pie.setBorderColor(color);
						pie.setPosition(location);
						pie.setProgress((float) millisLeft / FishingPlugin.SPOT_MOVE_MAX.toMillis());
						pie.render(graphics);
					}
				}
			}

			if (config.showSpotTiles())
			{
				Polygon poly = npc.getCanvasTilePoly();

				if (poly != null)
				{
					OverlayUtil.renderPolygon(graphics, poly, color.darker());
				}
			}

			if (config.showSpotIcons())
			{
				BufferedImage fishImage = fishImages.computeIfAbsent(spot, s -> itemManager.getImage(s.getFishSpriteId(), 1, false));

				if (fishImage != null)
				{
					Point imageLocation = Perspective.getCanvasImageLocation(client, npc.getLocalLocation(), fishImage, npc.getLogicalHeight());
					// academy: lift the icon clear of the move timer's pie, which sits on the spot's tile
					Point ground = Perspective.localToCanvas(client, npc.getLocalLocation(), client.getPlane());
					if (imageLocation != null && ground != null)
					{
						imageLocation = iconAbovePie(imageLocation, fishImage.getHeight(), ground);
					}
					if (imageLocation != null)
					{
						OverlayUtil.renderImageLocation(graphics, imageLocation, fishImage);
					}
				}
			}

			if (config.showSpotNames())
			{
				String text = spot.getName();
				Point textLocation = npc.getCanvasTextLocation(graphics, text, npc.getLogicalHeight() + 40);

				if (textLocation != null)
				{
					OverlayUtil.renderTextLocation(graphics, textLocation, text, color.darker());
				}
			}

			previousSpot = spot;
			previousLocation = npc.getWorldLocation();
		}

		return null;
	}

	/** academy: the pie's diameter (ProgressPieComponent's default) and the gap kept between it and the icon. */
	static final int PIE_DIAMETER = 25;
	static final int ICON_GAP = 2;

	/**
	 * academy: the icon's top-left, raised when needed so its bottom edge sits {@link #ICON_GAP} above the top of the move
	 * timer's pie centred on {@code pie} (RuneLite's layout: the fish over the spot, the timer on its tile).
	 */
	static Point iconAbovePie(Point icon, int iconHeight, Point pie)
	{
		int maxY = pie.getY() - PIE_DIAMETER / 2 - ICON_GAP - iconHeight;
		return icon.getY() <= maxY ? icon : new Point(icon.getX(), maxY);
	}
}
