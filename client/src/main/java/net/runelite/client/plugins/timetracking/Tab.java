/*
 * Copyright (c) 2018 Abex
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *     list of conditions and the following disclaimer.
 *  2. Redistributions in binary form must reproduce the above copyright notice,
 *     this list of conditions and the following disclaimer in the documentation
 *     and/or other materials provided with the distribution.
 *
 *  THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 *  ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 *  WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 *  DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 *  ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 *  (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 *  LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 *  ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 *  (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 *  SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.timetracking;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * academy: RuneLite's tabs with this world's item ids, less what 2009 has not: Bird Houses (Fossil Island), Grape
 * Patches (Hosidius) and the Farming Tick Offset (this world's growth cycles need no offset).
 */
@RequiredArgsConstructor
@Getter
public enum Tab
{
	OVERVIEW("Overview", 5340), // a full watering can
	CLOCK("Timers & Stopwatches", 2575), // Watch
	ALLOTMENT("Allotment Patches", 1965), // Cabbage
	FLOWER("Flower Patches", 6010), // Marigolds
	HERB("Herb Patches", 207), // grimy Ranarr
	TREE("Tree Patches", 1515), // Yew logs
	FRUIT_TREE("Fruit Tree Patches", 2114), // Pineapple
	HOPS("Hops Patches", 6006), // Barley
	BUSH("Bush Patches", 6018), // Poison ivy berries
	SPECIAL("Special Patches", 6004); // Mushroom

	public static final Tab[] FARMING_TABS = {HERB, TREE, FRUIT_TREE, SPECIAL, FLOWER, ALLOTMENT, BUSH, HOPS};

	private final String name;
	private final int itemID;
}
