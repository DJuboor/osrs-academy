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

/**
 * Includes Widget definitions for widgets used by the plugin.
 * <p>
 * academy: this client's interfaces. Its worn items (387 and the Equipment Stats screen) have a component for each slot: any child of theirs.
 * It has no guide prices interface; the group's storage is the bank window's other side.
 */
public enum Widget
{
	BANK(762, 73),
	BANK_INVENTORY(763, 0),
	EQUIPMENT(387, Widget.ANY),
	EQUIPMENT_EQUIPMENT(667, Widget.ANY),
	EQUIPMENT_INVENTORY(670, 0),
	DEPOSIT_BOX(11, 15),
	INVENTORY(149, 0),
	KEPT_ON_DEATH(102, 18),
	KEPT_ON_DEATH_LOST(102, 21),
	SHOP(620, 23),
	SHOP_INVENTORY(621, 0);

	private static final int ANY = -1;

	public final int groupId;
	public final int childId;

	Widget(final int groupId, final int childId)
	{
		this.groupId = groupId;
		this.childId = childId;
	}

	boolean is(final int widgetId)
	{
		return widgetId >>> 16 == this.groupId && (this.childId == ANY || (widgetId & 0xffff) == this.childId);
	}
}
