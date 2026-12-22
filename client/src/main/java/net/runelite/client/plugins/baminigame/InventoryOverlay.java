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

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;

/** The called arrows, bait or poison in the inventory (149) and worn items (387). */
class InventoryOverlay extends Overlay
{
	private static final int[] INTERFACES = {149, 387};

	private final Client client;
	private final ItemManager itemManager;
	private final BaMinigamePlugin plugin;
	private final BaMinigameConfig config;
	private final Cache<String, Image> fillCache = CacheBuilder.newBuilder().concurrencyLevel(1).maximumSize(32).build();

	@Inject
	private InventoryOverlay(Client client, ItemManager itemManager, BaMinigamePlugin plugin, BaMinigameConfig config)
	{
		super(plugin);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		this.client = client;
		this.itemManager = itemManager;
		this.plugin = plugin;
		this.config = config;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		final Color color = getColor(plugin.getRole(), config);
		if (color == null || config.inventoryHighlightMode() == InventoryHighlightMode.DISABLED)
		{
			return null;
		}

		for (int interfaceId : INTERFACES)
		{
			for (WidgetItem item : client.getWidgetItems(interfaceId))
			{
				if (item.getId() == plugin.getLastListenItemId() && item.getCanvasBounds() != null)
				{
					highlightItem(graphics, item, color);
				}
			}
		}
		return null;
	}

	/** The role's highlight, null for none (the collector's eggs aren't carried by colour). */
	static Color getColor(Role role, BaMinigameConfig config)
	{
		if (role == null)
		{
			return null;
		}
		switch (role)
		{
			case ATTACKER:
				return config.highlightArrows() ? config.highlightArrowColor() : null;
			case DEFENDER:
				return config.highlightBait() ? config.highlightBaitColor() : null;
			case HEALER:
				return config.highlightPoison() ? config.highlightPoisonColor() : null;
			default:
				return null;
		}
	}

	private void highlightItem(Graphics2D graphics, WidgetItem item, Color color)
	{
		final Rectangle bounds = item.getCanvasBounds();
		final Image image = config.inventoryHighlightMode() == InventoryHighlightMode.OUTLINE
			? itemManager.getItemOutline(item.getId(), item.getQuantity(), color)
			: getFillImage(item.getId(), item.getQuantity(), color);
		if (image != null)
		{
			graphics.drawImage(image, bounds.x, bounds.y, null);
		}
	}

	private Image getFillImage(int itemId, int quantity, Color color)
	{
		final String key = itemId + ":" + quantity + ":" + color.getRGB();
		final Image image = fillCache.getIfPresent(key);
		if (image == null)
		{
			// academy: the item's picture is drawn on a later client tick; the fill is made once it is
			final AsyncBufferedImage item = itemManager.getImage(itemId, quantity, false);
			fillCache.put(key, new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB));
			item.onLoaded(() -> fillCache.put(key, ImageUtil.fillImage(item, color)));
		}
		return image;
	}
}
