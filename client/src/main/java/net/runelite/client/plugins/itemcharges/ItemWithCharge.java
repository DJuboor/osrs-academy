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
package net.runelite.client.plugins.itemcharges;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Value;

/**
 * academy: RuneLite lists every charged item by its OSRS id; here an item's charges are read from its name in this
 * world's cache, which carries them ("Amulet of glory(4)", "Games necklace(8)", "Digsite pendant (5)", "Fungicide
 * spray 7", "Amulet of glory(t3)"), and its type from the name before them. A potion is any other item with 1 to 4
 * left that has a Drink option.
 */
@Value
class ItemWithCharge
{
	private static final Pattern CHARGES = Pattern.compile("^(.+?)\\s*(?:\\((?:t)?(\\d+)\\)|\\s(\\d+))$");

	private static final Map<String, ItemChargeType> TYPES = Map.ofEntries(
		Map.entry("amulet of glory", ItemChargeType.TELEPORT),
		Map.entry("games necklace", ItemChargeType.TELEPORT),
		Map.entry("ring of duelling", ItemChargeType.TELEPORT),
		Map.entry("skills necklace", ItemChargeType.TELEPORT),
		Map.entry("combat bracelet", ItemChargeType.TELEPORT),
		Map.entry("digsite pendant", ItemChargeType.TELEPORT),
		Map.entry("pharaoh's sceptre", ItemChargeType.TELEPORT),
		Map.entry("teleport crystal", ItemChargeType.TELEPORT),
		Map.entry("enchanted lyre", ItemChargeType.TELEPORT),
		Map.entry("ring of slaying", ItemChargeType.TELEPORT),
		Map.entry("ring of wealth", ItemChargeType.TELEPORT),
		Map.entry("watering can", ItemChargeType.WATERCAN),
		Map.entry("waterskin", ItemChargeType.WATERSKIN),
		Map.entry("imp-in-a-box", ItemChargeType.IMPBOX),
		Map.entry("ogre bellows", ItemChargeType.BELLOWS),
		Map.entry("fungicide spray", ItemChargeType.FUNGICIDE_SPRAY),
		Map.entry("guthix rest", ItemChargeType.GUTHIX_REST),
		Map.entry("potatoes", ItemChargeType.SACK),
		Map.entry("onions", ItemChargeType.SACK),
		Map.entry("cabbages", ItemChargeType.SACK),
		Map.entry("apples", ItemChargeType.FRUIT_BASKET),
		Map.entry("oranges", ItemChargeType.FRUIT_BASKET),
		Map.entry("strawberries", ItemChargeType.FRUIT_BASKET),
		Map.entry("bananas", ItemChargeType.FRUIT_BASKET),
		Map.entry("tomatoes", ItemChargeType.FRUIT_BASKET)
	);

	ItemChargeType type;
	int charges;

	/** The charges an item's name shows, or null; drinkable says whether it has a Drink option (for potions). */
	static ItemWithCharge forName(String name, boolean drinkable)
	{
		if (name == null)
		{
			return null;
		}
		Matcher m = CHARGES.matcher(name.trim());
		if (!m.matches())
		{
			return null;
		}
		int charges = Integer.parseInt(m.group(2) != null ? m.group(2) : m.group(3));
		ItemChargeType type = TYPES.get(m.group(1).toLowerCase());
		if (type == null && drinkable && charges >= 1 && charges <= 4 && m.group(2) != null)
		{
			type = ItemChargeType.POTION;
		}
		return type == null ? null : new ItemWithCharge(type, charges);
	}
}
