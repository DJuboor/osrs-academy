/*
 * Copyright (c) 2020, BegOsrs <https://github.com/begosrs>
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
package net.runelite.client.plugins.baminigame;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.components.TextComponent;
import net.runelite.client.util.QuantityFormatter;

/** The collector's eggs, and the defender's bait, logs and hammers, on the ground. */
class GroundItemsOverlay extends Overlay
{
	private static final int MAX_DISTANCE = 2500;
	// We must offset the text on the z-axis such that
	// it doesn't obscure the ground items below it.
	private static final int OFFSET_Z = 20;
	// The 15 pixel gap between each drawn ground item.
	private static final int STRING_GAP = 15;

	private final TextComponent textComponent = new TextComponent();
	private final Map<WorldPoint, Integer> offsetMap = new HashMap<>();
	private final Client client;
	private final BaMinigamePlugin plugin;
	private final BaMinigameConfig config;

	@Inject
	private GroundItemsOverlay(Client client, BaMinigamePlugin plugin, BaMinigameConfig config)
	{
		super(plugin);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		final Player player = client.getLocalPlayer();
		if (!config.showGroundItemHighlights() || plugin.getRole() == null || player == null)
		{
			return null;
		}

		offsetMap.clear();
		final LocalPoint localLocation = player.getLocalLocation();
		for (GroundItem item : plugin.getGroundItems().values())
		{
			final Color color = getColor(plugin.getRole(), item.getId(), plugin.getLastListen(), config);
			if (color == null)
			{
				continue;
			}

			final LocalPoint groundPoint = LocalPoint.fromWorld(client, item.getLocation());
			if (groundPoint == null || localLocation.distanceTo(groundPoint) > MAX_DISTANCE)
			{
				continue;
			}

			if (config.highlightGroundTiles())
			{
				final Polygon poly = Perspective.getCanvasTilePoly(client, groundPoint);
				if (poly != null)
				{
					OverlayUtil.renderPolygon(graphics, poly, color);
				}
			}

			final String text = item.getQuantity() > 1
				? item.getName() + " (" + QuantityFormatter.quantityToStackSize(item.getQuantity()) + ")" : item.getName();
			final Point textPoint = Perspective.getCanvasTextLocation(client, graphics, groundPoint, text, OFFSET_Z);
			if (textPoint == null)
			{
				continue;
			}

			final int offset = offsetMap.merge(item.getLocation(), 1, Integer::sum) - 1;
			textComponent.setText(text);
			textComponent.setColor(color);
			textComponent.setPosition(new java.awt.Point(textPoint.getX(), textPoint.getY() - STRING_GAP * offset));
			textComponent.render(graphics);
		}

		return null;
	}

	/** An item's colour for a role, null when it isn't marked for it. */
	static Color getColor(Role role, int itemId, String listen, BaMinigameConfig config)
	{
		switch (itemId)
		{
			case BaIds.RED_EGG:
			case BaIds.GREEN_EGG:
			case BaIds.BLUE_EGG:
			case BaIds.YELLOW_EGG:
			{
				final GroundEggsMode mode = config.highlightGroundEggsMode();
				final boolean called = itemId == BaIds.YELLOW_EGG || role == Role.COLLECTOR && role.getListenItemId(listen) == itemId;
				return role == Role.COLLECTOR && (mode == GroundEggsMode.ALL || mode == GroundEggsMode.CALLED && called)
					? BaMinigamePlugin.getEggColor(itemId) : null;
			}
			case BaIds.TOFU:
			case BaIds.WORMS:
			case BaIds.CRACKERS:
				return role == Role.DEFENDER && config.highlightGroundBait() ? config.highlightGroundBaitColor() : null;
			case BaIds.LOGS:
			case BaIds.HAMMER:
				return role == Role.DEFENDER && config.highlightGroundLogsHammer() ? config.highlightGroundLogsHammerColor() : null;
			default:
				return null;
		}
	}
}
