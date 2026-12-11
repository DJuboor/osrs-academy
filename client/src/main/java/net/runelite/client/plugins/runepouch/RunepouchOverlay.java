/*
 * Copyright (c) 2017, Tyler <http://github.com/tylerthardy>
 * Copyright (c) 2022, Adam <Adam@sigterm.info>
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
package net.runelite.client.plugins.runepouch;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.Point;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import static net.runelite.client.plugins.runepouch.RunepouchConfig.RunepouchOverlayMode.BOTH;
import static net.runelite.client.plugins.runepouch.RunepouchConfig.RunepouchOverlayMode.MOUSE_HOVER;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;

/**
 * academy: RuneLite's over the academy's rune pouch (objs 14659 and 14660, the server's content.slayer RewardItems) where the
 * inventory (149), the bank (762) and the inventory beside it (763) drew it this frame (its WidgetItemOverlay isn't
 * here). OSRS's rune pouch varbits are the world's varps 3440-3444 here (the server's RunePouchVarps, rt4.AcademyRunePouch),
 * each a rune's obj id | amount << 16, the fifth the rune collector's; the icons are RuneLite's for the runes 530 has.
 */
class RunepouchOverlay extends Overlay
{
	private static final int[] INTERFACES = {149, 762, 763};
	private static final int[] POUCHES = {14659, 14660};
	private static final int FIRST_VARP = 3440;
	static final int NUM_SLOTS = 5;
	private static final int IMAGE_SIZE = 11;
	/** 530's runes by obj id, in RUNE_IMAGES' order. */
	private static final int[] RUNE_IDS = {556, 555, 557, 554, 558, 562, 560, 565, 564, 561, 563, 559, 566, 9075, 4695, 4698, 4696, 4699, 4694, 4697};
	private static final BufferedImage[] RUNE_IMAGES = {
		ImageUtil.loadImageResource(RunepouchOverlay.class, "air_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "water_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "earth_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "fire_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "mind_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "chaos_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "death_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "blood_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "cosmic_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "nature_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "law_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "body_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "soul_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "astral_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "mist_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "mud_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "dust_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "lava_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "steam_rune.png"),
		ImageUtil.loadImageResource(RunepouchOverlay.class, "smoke_rune.png"),
	};

	private final Client client;
	private final RunepouchConfig config;
	private final TooltipManager tooltipManager;
	private final ItemManager itemManager;

	@Inject
	RunepouchOverlay(Client client, RunepouchConfig config, TooltipManager tooltipManager, ItemManager itemManager)
	{
		this.tooltipManager = tooltipManager;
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
				if (widgetItem.getCanvasBounds() != null && (widgetItem.getId() == POUCHES[0] || widgetItem.getId() == POUCHES[1]))
				{
					renderItemOverlay(graphics, widgetItem);
				}
			}
		}
		return null;
	}

	/** The pouch's slots from its varps: {rune obj ids, amounts}, an empty slot 0 in both. */
	static int[][] contents(int[] varps)
	{
		final int[] runeIds = new int[NUM_SLOTS];
		final int[] amounts = new int[NUM_SLOTS];
		for (int i = 0; i < NUM_SLOTS; i++)
		{
			runeIds[i] = varps[i] == 0 ? 0 : varps[i] & 0xFFFF;
			amounts[i] = varps[i] >>> 16;
		}
		return new int[][]{runeIds, amounts};
	}

	private void renderItemOverlay(Graphics2D graphics, WidgetItem widgetItem)
	{
		final int[] varps = new int[NUM_SLOTS];
		for (int i = 0; i < NUM_SLOTS; i++)
		{
			varps[i] = client.getVarpValue(FIRST_VARP + i);
		}
		final int[][] contents = contents(varps);
		final int[] runeIds = contents[0];
		final int[] amounts = contents[1];
		int num = 0;

		for (int i = 0; i < NUM_SLOTS; i++)
		{
			if (runeIds[i] != 0 && amounts[i] > 0)
			{
				++num;
			}
		}

		if (num == 0)
		{
			return;
		}

		final RunepouchConfig.RunepouchOverlayMode overlayMode = config.runePouchOverlayMode();
		if (overlayMode != MOUSE_HOVER)
		{
			if (num < 4)
			{
				renderList(graphics, widgetItem, runeIds, amounts);
			}
			else
			{
				renderGrid(graphics, widgetItem, runeIds, amounts, num);
			}
		}

		final Point mousePos = client.getMouseCanvasPosition();
		if (widgetItem.getCanvasBounds().contains(mousePos.getX(), mousePos.getY())
			&& (overlayMode == MOUSE_HOVER || overlayMode == BOTH))
		{
			final StringBuilder tooltipBuilder = new StringBuilder();
			for (int i = 0; i < NUM_SLOTS; ++i)
			{
				final int runeId = runeIds[i];
				final int amount = amounts[i];
				if (runeId != 0 && amount > 0)
				{
					ItemComposition rune = itemManager.getItemComposition(runeId);
					tooltipBuilder
						.append(amount)
						.append(' ')
						.append(ColorUtil.wrapWithColorTag(rune.getName(), Color.YELLOW))
						.append("</br>");
				}
			}

			final String tooltip = tooltipBuilder.toString();
			tooltipManager.add(new Tooltip(tooltip));
		}
	}

	private void renderList(Graphics2D graphics, WidgetItem widgetItem, int[] runeIds, int[] amounts)
	{
		graphics.setFont(FontManager.getRunescapeSmallFont());

		final Rectangle location = widgetItem.getCanvasBounds();
		int runeNum = -1;
		for (int i = 0; i < NUM_SLOTS; ++i)
		{
			final int runeId = runeIds[i];
			final int amount = amounts[i];

			if (runeId == 0 || amount <= 0)
			{
				continue;
			}

			++runeNum;

			final String text = formatNumber(amount);
			final int textX = location.x + 11;
			final int textY = location.y + 12 + (graphics.getFontMetrics().getHeight() - 1) * runeNum;

			graphics.setColor(Color.BLACK);
			graphics.drawString(text, textX + 1, textY + 1);

			graphics.setColor(config.fontColor());
			graphics.drawString(text, textX, textY);

			BufferedImage image = getRuneImage(runeId);
			if (image != null)
			{
				OverlayUtil.renderImageLocation(graphics,
					new Point(
						location.x - 1,
						location.y + graphics.getFontMetrics().getHeight() * runeNum - 1
					),
					image);
			}
		}
	}

	private void renderGrid(Graphics2D graphics, WidgetItem widgetItem, int[] runeIds, int[] amounts, int numRunes)
	{
		final Rectangle location = widgetItem.getCanvasBounds();
		int c = 0;
		for (int i = 0; i < NUM_SLOTS; ++i)
		{
			final int runeId = runeIds[i];
			final int amount = amounts[i];

			if (runeId == 0 || amount <= 0)
			{
				continue;
			}

			final int iconX = location.x + 2 + (c % 2 == 1 ? IMAGE_SIZE + 2 /* pad */ + 2 /* bar offset */ : 0);
			final int iconY = numRunes > 4 ?
				location.y - 1 + (c / 2) * IMAGE_SIZE :
				location.y + 5 + (c >= 2 ? IMAGE_SIZE + 2 /* pad */ : 0);
			c++;

			BufferedImage image = getRuneImage(runeId);
			if (image != null)
			{
				OverlayUtil.renderImageLocation(graphics,
					new Point(iconX, iconY),
					image);
			}

			final int height;
			final Color color;

			if (amount < 1000)
			{
				// with <1k runes, the bar is shown in red with 100 increments
				height = amount / 100;
				color = Color.RED;
			}
			else
			{
				// with >=1k runes, the bar is shown in 1000 increments capped at 10k
				height = Math.min(10, amount / 1000);
				color = Color.GREEN;
			}

			graphics.setColor(color);
			graphics.fillRect(iconX + IMAGE_SIZE, iconY + 1 + (10 - height), 2, height);
		}
	}

	/** A rune's icon by its obj id, null for a rune RuneLite has none for. */
	static BufferedImage getRuneImage(int runeId)
	{
		for (int i = 0; i < RUNE_IDS.length; i++)
		{
			if (RUNE_IDS[i] == runeId)
			{
				return RUNE_IMAGES[i];
			}
		}
		return null;
	}

	private static String formatNumber(int amount)
	{
		return amount < 1000 ? String.valueOf(amount) : amount / 1000 + "K";
	}
}
