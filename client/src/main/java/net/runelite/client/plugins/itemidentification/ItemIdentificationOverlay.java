/*
 * Copyright (c) 2019, Hydrox6 <ikada@protonmail.ch>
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
package net.runelite.client.plugins.itemidentification;

import javax.inject.Inject;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Shape;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.TextComponent;

/**
 * academy: RuneLite's WidgetItemOverlay is the part that walks the items; here a plain overlay over the items the
 * inventory (149), the bank (762) and the inventory beside it (763) drew this frame, as Item Charges does. A noted
 * item reads as its unnoted one (RuneLite's ItemManager.canonicalize).
 */
class ItemIdentificationOverlay extends Overlay
{
	private static final int[] INTERFACES = {149, 762, 763};

	private final Client client;
	private final ItemIdentificationConfig config;
	private final ItemManager itemManager;

	@Inject
	ItemIdentificationOverlay(Client client, ItemIdentificationConfig config, ItemManager itemManager)
	{
		this.client = client;
		this.config = config;
		this.itemManager = itemManager;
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
				if (widgetItem.getCanvasBounds() != null && !bankTabIcon(widgetItem.getWidgetId()))
				{
					renderItemOverlay(graphics, widgetItem.getId(), widgetItem);
				}
			}
		}
		return null;
	}

	/** academy: a bank tab's icon (762:26..42) is no item of the bank: RuneLite names none, and the "New" mark sits there. */
	static boolean bankTabIcon(int widgetId)
	{
		int child = widgetId & 0xffff;
		return widgetId >>> 16 == 762 && child >= 26 && child <= 42;
	}

	private void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem widgetItem)
	{
		ItemIdentification iden = findItemIdentification(itemId);
		if (iden == null || !iden.type.enabled.test(config))
		{
			return;
		}

		graphics.setFont(FontManager.getRunescapeSmallFont());
		final Shape whole = graphics.getClip();
		graphics.clip(widgetItem.getClip()); // a half-scrolled row's label ends with its item
		renderText(graphics, widgetItem.getCanvasBounds(), iden);
		graphics.setClip(whole);
	}

	private void renderText(Graphics2D graphics, Rectangle bounds, ItemIdentification iden)
	{
		final TextComponent textComponent = new TextComponent();
		textComponent.setPosition(new Point(bounds.x - 1, bounds.y + bounds.height - 1));
		textComponent.setColor(config.textColor());
		switch (config.identificationType())
		{
			case SHORT:
				textComponent.setText(iden.label()); // academy: four letters
				break;
			case MEDIUM:
				textComponent.setText(iden.medName);
				break;
		}
		textComponent.render(graphics);
	}

	private ItemIdentification findItemIdentification(final int itemID)
	{
		ItemComposition item = itemManager.getItemComposition(itemID);
		final int realItemId = item != null && item.getNote() != -1 ? item.getLinkedNoteId() : itemID;
		return ItemIdentification.get(realItemId);
	}
}
