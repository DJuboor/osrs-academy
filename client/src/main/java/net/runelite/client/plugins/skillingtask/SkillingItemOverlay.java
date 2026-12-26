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
package net.runelite.client.plugins.skillingtask;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.TextComponent;

/**
 * academy: the Slayer plugin's count on its items (SlayerOverlay), on the gatherer's gem and ring, the satchel and the skilling capes:
 * 149 the inventory, 387 worn items.
 */
class SkillingItemOverlay extends Overlay
{
	static final int GEM = 14710;
	private static final int[] INTERFACES = {149, 387};
	private static final Set<Integer> ITEMS = Set.of(GEM, 14708, 14702, 14703,
		14725, 14726, 14727, 14728, 14729, 14730, 14731, 14732, 14733); // the gatherer's ring, (8) to (1) and eternal

	private final Client client;
	private final SkillingSlayerConfig config;
	private final SkillingSlayerPlugin plugin;

	@Inject
	private SkillingItemOverlay(Client client, SkillingSlayerPlugin plugin, SkillingSlayerConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showItemOverlay() || plugin.getTarget() == null)
		{
			return null;
		}

		for (int interfaceId : INTERFACES)
		{
			for (WidgetItem widgetItem : client.getWidgetItems(interfaceId))
			{
				final Rectangle bounds = widgetItem.getCanvasBounds();
				if (bounds != null && ITEMS.contains(widgetItem.getId()))
				{
					graphics.setFont(FontManager.getRunescapeSmallFont());
					final TextComponent textComponent = new TextComponent();
					textComponent.setText(String.valueOf(plugin.getAmount()));
					textComponent.setPosition(new Point(bounds.x - 1, bounds.y - 1 + graphics.getFontMetrics().getHeight()));
					textComponent.render(graphics);
				}
			}
		}
		return null;
	}
}
