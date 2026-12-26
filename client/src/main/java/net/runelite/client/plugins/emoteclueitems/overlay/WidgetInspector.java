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
import rt4.AcademyBankWorn;

/**
 * Utility class with Runescape item container widget inspection functionality.
 *
 * @author Lars van Soest
 * @since 1.2.0
 */
public abstract class WidgetInspector
{
	/** academy: the group storage's varp: bit 0 the player has a group, bit 1 the bank window shows the group's storage (the server's GroupStorage). */
	private static final int GROUP_STORAGE_VARP = 3560;

	/** academy: whether the player has a group to share a storage with. */
	public static boolean hasGroupStorage(final Client client)
	{
		return (client.getVarpValue(GROUP_STORAGE_VARP) & 1) != 0;
	}

	/** academy: whether the bank window and its item container (95) hold the group's storage. */
	public static boolean isGroupStorageShown(final Client client)
	{
		return (client.getVarpValue(GROUP_STORAGE_VARP) & 2) != 0;
	}

	/**
	 * Finds the item container that a widget's item is in.
	 *
	 * @param widgetId the widget the item was drawn in.
	 * @return the container, or null if the plugin does not support it.
	 */
	static WidgetContainer InspectItemContainer(final Client client, final int widgetId)
	{
		if (Widget.BANK.is(widgetId))
		{
			return isGroupStorageShown(client) ? WidgetContainer.GroupStorage : WidgetContainer.Bank;
		}
		if (AcademyBankWorn.wornItem(widgetId))
		{
			return WidgetContainer.Equipment;
		}
		for (final Widget widget : Widget.values())
		{
			if (widget.is(widgetId))
			{
				return containerOf(widget);
			}
		}
		return null;
	}

	private static WidgetContainer containerOf(final Widget widget)
	{
		switch (widget)
		{
			case EQUIPMENT:
			case EQUIPMENT_EQUIPMENT:
				return WidgetContainer.Equipment;
			case DEPOSIT_BOX:
				return WidgetContainer.DepositBox;
			case KEPT_ON_DEATH:
			case KEPT_ON_DEATH_LOST:
				return WidgetContainer.KeptOnDeath;
			case SHOP:
				return WidgetContainer.Shop;
			case BANK:
				return WidgetContainer.Bank;
			default:
				return WidgetContainer.Inventory;
		}
	}
}
