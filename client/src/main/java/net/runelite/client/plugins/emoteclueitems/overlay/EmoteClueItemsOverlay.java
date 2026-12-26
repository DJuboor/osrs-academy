/*
 * BSD 2-Clause License
 *
 * Copyright (c) 2020, Lars van Soest
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package net.runelite.client.plugins.emoteclueitems.overlay;

import net.runelite.api.Client;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.emoteclueitems.EmoteClueItemsConfig;
import net.runelite.client.plugins.emoteclueitems.EmoteClueItemsImages;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClue;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueAssociations;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueDifficulty;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueItem;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.ImageComponent;

import java.awt.*;
import java.util.Arrays;
import java.util.Objects;

/**
 * Scans and marks items required for emote clue scroll steps.
 * <p>
 * academy: RuneLite's WidgetItemOverlay isn't on this client, so the items are the ones the interfaces drew this frame, as Item Identification reads them.
 *
 * @author Lars van Soest
 * @since 1.0.4
 */
public class EmoteClueItemsOverlay extends Overlay
{
	private static final int[] INTERFACES = Arrays.stream(Widget.values()).mapToInt(widget -> widget.groupId).distinct().toArray();

	private final EmoteClueItemsConfig config;
	private final ItemManager itemManager;

	// Single object allocations, re-used every sequential iteration.
	private final Point point;
	private final Client client;
	private int x;
	private int y;

	public EmoteClueItemsOverlay(final Client client, final ItemManager itemManager, final EmoteClueItemsConfig config)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.config = config;
		this.point = new Point();
		super.setPosition(OverlayPosition.DYNAMIC);
		super.setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(final Graphics2D graphics)
	{
		for (final int interfaceId : INTERFACES)
		{
			for (final WidgetItem itemWidget : this.client.getWidgetItems(interfaceId))
			{
				if (Objects.nonNull(itemWidget.getCanvasBounds()))
				{
					final Shape clip = graphics.getClip();
					graphics.clip(itemWidget.getClip()); // a half-scrolled row's ribbon ends with its item
					this.renderItemOverlay(graphics, itemWidget.getId(), itemWidget);
					graphics.setClip(clip);
				}
			}
		}
		return null;
	}

	private void renderItemOverlay(final Graphics2D graphics, final int itemId, final WidgetItem itemWidget)
	{
		final WidgetContainer widgetContainer = WidgetInspector.InspectItemContainer(this.client, itemWidget.getWidgetId());

		// Filter unsupported and turned off interfaces.
		if (Objects.isNull(widgetContainer) || !this.interfaceGroupSettingEnabled(widgetContainer))
		{
			return;
		}

		final EmoteClueItem emoteClueItem = EmoteClueAssociations.ItemIdToEmoteClueItem.get(EmoteClueAssociations.canonicalize(this.itemManager, itemId));

		// Filter items not required for emote clues.
		if (Objects.isNull(emoteClueItem))
		{
			return;
		}

		final Rectangle bounds = itemWidget.getCanvasBounds();
		this.x = bounds.x + bounds.width + this.getXOffset(widgetContainer);
		this.y = bounds.y;

		Arrays.stream(EmoteClueAssociations.EmoteClueItemToEmoteClues.get(emoteClueItem))
				.map(EmoteClue::getEmoteClueDifficulty)
				.distinct()
				.filter(this::difficultySettingEnabled)
				.map(RibbonComponent::ofDifficulty)
				.forEach(ribbon ->
		{
			this.point.setLocation(this.x, this.y);
			ribbon.setPreferredLocation(this.point);
			ribbon.render(graphics);
			this.y += ribbon.getBounds().getHeight() + 1;
		});
	}

	private boolean difficultySettingEnabled(final EmoteClueDifficulty difficulty) {
		switch (difficulty)
		{
			case Easy:
				return this.config.highlightEasy();
			case Medium:
				return this.config.highlightMedium();
			case Hard:
				return this.config.highlightHard();
			default:
				return false;
		}
	}

	private boolean interfaceGroupSettingEnabled(final WidgetContainer widgetContainer)
	{
		switch (widgetContainer)
		{
			case Bank:
				return this.config.highlightBank();
			case DepositBox:
				return this.config.highlightDepositBox();
			case Inventory:
				return this.config.highlightInventory();
			case Equipment:
				return this.config.highlightEquipment();
			case Shop:
				return this.config.highlightShop();
			case KeptOnDeath:
				return this.config.highlightKeptOnDeath();
			case GroupStorage:
				return this.config.highlightGroupStorage();
			default:
				return false;
		}
	}

	private int getXOffset(final WidgetContainer widgetContainer)
	{
		return widgetContainer == WidgetContainer.Equipment ? -10 : -5;
	}

	private static final class RibbonComponent
	{
		static final ImageComponent EASY = new ImageComponent(EmoteClueItemsImages.Icons.RuneScape.EmoteClue.Ribbon.EASY);
		static final ImageComponent MEDIUM = new ImageComponent(EmoteClueItemsImages.Icons.RuneScape.EmoteClue.Ribbon.MEDIUM);
		static final ImageComponent HARD = new ImageComponent(EmoteClueItemsImages.Icons.RuneScape.EmoteClue.Ribbon.HARD);

		public static ImageComponent ofDifficulty(final EmoteClueDifficulty difficulty)
		{
			switch (difficulty)
			{
				case Easy:
					return EASY;
				case Medium:
					return MEDIUM;
				default:
					return HARD;
			}
		}
	}


}
