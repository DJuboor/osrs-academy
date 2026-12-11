/*
 * Copyright (c) 2025 Abex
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
package net.runelite.client.plugins.runecraft;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * academy: RuneLite's over the items the inventory (149) and the bank's inventory (763) drew this frame (its
 * WidgetItemOverlay isn't here), with the amounts and fills left the world sends (EssencePouches) instead of OSRS's
 * pouch varbits. A pouch's charges are exact here (the world takes one an essence, where OSRS's wear is random), so the
 * fills left are counted rather than estimated. Nothing is drawn on a world that doesn't send them. There's no
 * colossal pouch in 530.
 */
class EssencePouchOverlay extends Overlay
{
	private static final int[] INTERFACES = {149, 763};

	private final Client client;
	private final RunecraftConfig config;

	@Inject
	EssencePouchOverlay(Client client, RunecraftConfig config)
	{
		this.client = client;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		for (int interfaceId : INTERFACES)
		{
			for (WidgetItem widgetItem : client.getWidgetItems(interfaceId))
			{
				if (widgetItem.getCanvasBounds() != null)
				{
					renderItemOverlay(graphics, widgetItem.getId(), widgetItem);
				}
			}
		}
		return null;
	}

	private void renderItemOverlay(Graphics2D g, int itemId, WidgetItem widgetItem)
	{
		EssencePouches.Pouch pouch = EssencePouches.Pouch.forItem(itemId);
		if (pouch == null)
		{
			return;
		}
		boolean degraded = itemId == pouch.getDecayedId();
		int varp = client.getVarpValue(EssencePouches.FIRST_VARP + pouch.ordinal());
		if (!EssencePouches.sent(varp))
		{
			return;
		}

		Rectangle pt = widgetItem.getCanvasBounds();

		if (config.showPouch())
		{
			int limit = EssencePouches.room(pouch, varp);
			int amount = EssencePouches.amount(pouch, varp);

			if (amount > 0 && amount != limit)
			{
				g.setColor(Color.YELLOW);
			}
			else
			{
				g.setColor(Color.CYAN);
			}

			g.drawString("" + amount, pt.x, pt.y + 15);
		}

		int remFills = EssencePouches.fillsLeft(pouch, varp);
		if (remFills >= 0 && config.pouchDegrade())
		{
			if (degraded)
			{
				g.setColor(Color.RED);
			}
			else if (remFills <= 1)
			{
				g.setColor(Color.YELLOW);
			}
			else
			{
				g.setColor(Color.CYAN);
			}
			g.drawString("" + remFills, pt.x, pt.y + 30);
		}
	}
}
