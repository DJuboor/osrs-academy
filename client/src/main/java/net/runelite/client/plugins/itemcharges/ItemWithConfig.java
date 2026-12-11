/*
 * Copyright (c) 2021, Adam <Adam@sigterm.info>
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
package net.runelite.client.plugins.itemcharges;

import com.google.common.collect.ImmutableMap;
import java.util.Map;
import javax.annotation.Nullable;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** academy: the items whose charges the world keeps to itself, counted from its messages; this world's ids. */
@AllArgsConstructor
@Getter
enum ItemWithConfig
{
	BINDING_NECKLACE(5521, ItemChargeConfig.KEY_BINDING_NECKLACE, ItemChargeType.BINDING_NECKLACE),
	RING_OF_FORGING(2568, ItemChargeConfig.KEY_RING_OF_FORGING, ItemChargeType.RING_OF_FORGING),
	BRACELET_OF_CLAY(11074, ItemChargeConfig.KEY_BRACELET_OF_CLAY, ItemChargeType.BRACELET_OF_CLAY),
	SLAYER_HELMET_RING(14669, ItemChargeConfig.KEY_SLAYER_HELMET_RING, ItemChargeType.TELEPORT),
	// the Max hoods (red, fire, blue, green, black, rainbow) with a slayer helmet in them: its ring's charges, shown when it has any
	MAX_HOOD(14664, ItemChargeConfig.KEY_MAX_HOOD_RING, ItemChargeType.TELEPORT),
	FIRE_MAX_HOOD(14691, ItemChargeConfig.KEY_MAX_HOOD_RING, ItemChargeType.TELEPORT),
	BLUE_MAX_HOOD(14693, ItemChargeConfig.KEY_MAX_HOOD_RING, ItemChargeType.TELEPORT),
	GREEN_MAX_HOOD(14695, ItemChargeConfig.KEY_MAX_HOOD_RING, ItemChargeType.TELEPORT),
	BLACK_MAX_HOOD(14697, ItemChargeConfig.KEY_MAX_HOOD_RING, ItemChargeType.TELEPORT),
	RAINBOW_MAX_HOOD(14699, ItemChargeConfig.KEY_MAX_HOOD_RING, ItemChargeType.TELEPORT);

	private final int itemId;
	private final String configKey;
	private final ItemChargeType type;

	private static final Map<Integer, ItemWithConfig> ID_MAP;

	static
	{
		ImmutableMap.Builder<Integer, ItemWithConfig> builder = new ImmutableMap.Builder<>();

		for (ItemWithConfig item : values())
		{
			builder.put(item.getItemId(), item);
		}
		// the Fire max hoods in the other colours and every skillcape's hood (cape + 2) hold a helmet as the Max hood does
		for (int hood : new int[]{14718, 14720, 14722, 14724})
		{
			builder.put(hood, MAX_HOOD);
		}
		for (int cape : new int[]{9747, 9753, 9750, 9768, 9756, 9759, 9762, 9801, 9807, 9783, 9798, 9804, 9780, 9795, 9792, 9774, 9771, 9777, 9786, 9810, 9765, 9948, 9789, 12169})
		{
			builder.put(cape + 2, MAX_HOOD);
		}

		ID_MAP = builder.build();
	}

	@Nullable
	static ItemWithConfig findItem(int itemId)
	{
		return ID_MAP.get(itemId);
	}
}
