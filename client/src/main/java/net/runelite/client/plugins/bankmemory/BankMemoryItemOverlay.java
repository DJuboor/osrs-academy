/*
 * Copyright (c) 2020, Samuel Holloway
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
package net.runelite.client.plugins.bankmemory;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/** How many of the inventory item under the mouse are in the bank. */
class BankMemoryItemOverlay extends Overlay
{
	private static final int INVENTORY_ITEMS = 149 << 16;

	private final Client client;
	private final BankMemoryConfig config;
	private final TooltipManager tooltipManager;
	private final BankItems items;
	private Map<Integer, Integer> banked = Map.of();

	BankMemoryItemOverlay(Client client, BankMemoryConfig config, TooltipManager tooltipManager, BankItems items)
	{
		setPosition(OverlayPosition.TOOLTIP);
		setLayer(OverlayLayer.ABOVE_WIDGETS); // academy: this frame's menu is made by then
		setPriority(PRIORITY_LOW);
		this.client = client;
		this.config = config;
		this.tooltipManager = tooltipManager;
		this.items = items;
	}

	/** The bank to count in, or null; on the game's thread. */
	void setBank(BankSave bank)
	{
		banked = bank == null ? Map.of() : BankSave.counts(bank.getItemData());
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (banked.isEmpty() || !config.showTooltips())
		{
			return null;
		}
		MenuEntry[] menuEntries = client.getMenuEntries();
		if (menuEntries.length < 1 || menuEntries[menuEntries.length - 1].getParam1() != INVENTORY_ITEMS)
		{
			return null;
		}
		WidgetItem item = client.getWidgetItem(INVENTORY_ITEMS, menuEntries[menuEntries.length - 1].getParam0());
		Integer count = item == null ? null : banked.get(items.unnoted(item.getId()));
		if (count != null)
		{
			tooltipManager.add(new Tooltip("Banked: " + count));
		}
		return null;
	}
}
