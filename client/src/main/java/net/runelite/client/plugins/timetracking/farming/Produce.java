/*
 * Copyright (c) 2018 Abex
 * Copyright (c) 2018, NotFoxtrot <https://github.com/NotFoxtrot>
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
package net.runelite.client.plugins.timetracking.farming;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * academy: the crops of this world's Farming (the server's content.skill.farming.Plantable, in its order and with its
 * varbit values): what a patch's varbit shows, its icon (the server's item ids), and how fast it grows (the server's
 * PatchType minutes a stage, before the world's farming_growth dial). stages counts a crop's growing states and its
 * grown one, as RuneLite's; harvestStages the states of a grown crop that refills (fruit, berries, spines).
 */
@RequiredArgsConstructor
@Getter
public enum Produce
{
	WEEDS("Weeds", null, 6055, 5, 4, 0, 0, 1),
	SCARECROW("Scarecrow", PatchImplementation.FLOWER, 6059, 0, 4, 33, 0, 1),

	// Flowers
	MARIGOLD("Marigold", PatchImplementation.FLOWER, 6010, 5, 4, 8),
	ROSEMARY("Rosemary", PatchImplementation.FLOWER, 6014, 5, 4, 13),
	NASTURTIUM("Nasturtium", PatchImplementation.FLOWER, 6012, 5, 4, 18),
	WOAD("Woad", PatchImplementation.FLOWER, 1793, 5, 4, 23),
	LIMPWURT("Limpwurt", PatchImplementation.FLOWER, 225, 5, 4, 28),
	WHITE_LILY("White lily", PatchImplementation.FLOWER, 14583, 5, 4, 37),

	// Allotments
	POTATO("Potato", PatchImplementation.ALLOTMENT, 1942, 10, 4, 6),
	ONION("Onion", PatchImplementation.ALLOTMENT, 1957, 10, 4, 13),
	CABBAGE("Cabbage", PatchImplementation.ALLOTMENT, 1965, 10, 4, 20),
	TOMATO("Tomato", PatchImplementation.ALLOTMENT, 1982, 10, 4, 27),
	SWEETCORN("Sweetcorn", PatchImplementation.ALLOTMENT, 5986, 10, 6, 34),
	STRAWBERRY("Strawberry", PatchImplementation.ALLOTMENT, 5504, 10, 6, 43),
	WATERMELON("Watermelon", PatchImplementation.ALLOTMENT, 5982, 10, 8, 52),

	// Hops
	BARLEY("Barley", PatchImplementation.HOPS, 6006, 10, 4, 49),
	HAMMERSTONE("Hammerstone", PatchImplementation.HOPS, 5994, 10, 4, 4),
	ASGARNIAN("Asgarnian", PatchImplementation.HOPS, 5996, 10, 5, 11),
	JUTE("Jute", PatchImplementation.HOPS, 5931, 10, 5, 56),
	YANILLIAN("Yanillian", PatchImplementation.HOPS, 5998, 10, 6, 19),
	KRANDORIAN("Krandorian", PatchImplementation.HOPS, 6000, 10, 7, 28),
	WILDBLOOD("Wildblood", PatchImplementation.HOPS, 6002, 10, 8, 38),

	// Trees
	OAK("Oak", PatchImplementation.TREE, 1521, 40, 4, 8),
	WILLOW("Willow", PatchImplementation.TREE, 1519, 40, 6, 15),
	MAPLE("Maple", PatchImplementation.TREE, 1517, 40, 8, 24),
	YEW("Yew", PatchImplementation.TREE, 1515, 40, 10, 35),
	MAGIC("Magic", PatchImplementation.TREE, 1513, 40, 12, 48),

	// Fruit trees
	APPLE("Apple", PatchImplementation.FRUIT_TREE, 1955, 160, 6, 8, 40, 7),
	BANANA("Banana", PatchImplementation.FRUIT_TREE, 1963, 160, 6, 35, 40, 7),
	ORANGE("Orange", PatchImplementation.FRUIT_TREE, 2108, 160, 6, 72, 40, 7),
	CURRY("Curry", PatchImplementation.FRUIT_TREE, 5970, 160, 6, 99, 40, 7),
	PINEAPPLE("Pineapple", PatchImplementation.FRUIT_TREE, 2114, 160, 6, 136, 40, 7),
	PAPAYA("Papaya", PatchImplementation.FRUIT_TREE, 5972, 160, 6, 163, 40, 7),
	PALM("Palm", PatchImplementation.FRUIT_TREE, 5974, 160, 6, 200, 40, 7),

	// Bushes
	REDBERRIES("Redberry", PatchImplementation.BUSH, 1951, 20, 5, 5, 20, 5),
	CADAVABERRIES("Cadavaberry", PatchImplementation.BUSH, 753, 20, 6, 15, 20, 5),
	DWELLBERRIES("Dwellberry", PatchImplementation.BUSH, 2126, 20, 7, 26, 20, 5),
	JANGERBERRIES("Jangerberry", PatchImplementation.BUSH, 247, 20, 8, 38, 20, 5),
	WHITEBERRIES("Whiteberry", PatchImplementation.BUSH, 239, 20, 8, 51, 20, 5),
	POISON_IVY("Poison ivy", PatchImplementation.BUSH, 6018, 20, 8, 197, 20, 5),

	// Herbs, in the server's order (a diseased herb's value counts them from Guam)
	GUAM("Guam", PatchImplementation.HERB, 249, 20, 4, 4),
	MARRENTILL("Marrentill", PatchImplementation.HERB, 251, 20, 4, 11),
	TARROMIN("Tarromin", PatchImplementation.HERB, 253, 20, 4, 18),
	HARRALANDER("Harralander", PatchImplementation.HERB, 255, 20, 4, 25),
	RANARR("Ranarr", PatchImplementation.HERB, 257, 20, 4, 32),
	AVANTOE("Avantoe", PatchImplementation.HERB, 261, 20, 4, 39),
	TOADFLAX("Toadflax", PatchImplementation.HERB, 2998, 20, 4, 46),
	IRIT("Irit", PatchImplementation.HERB, 259, 20, 4, 53),
	KWUARM("Kwuarm", PatchImplementation.HERB, 263, 20, 4, 68),
	SNAPDRAGON("Snapdragon", PatchImplementation.HERB, 3000, 20, 4, 75),
	CADANTINE("Cadantine", PatchImplementation.HERB, 265, 20, 4, 82),
	LANTADYME("Lantadyme", PatchImplementation.HERB, 2481, 20, 4, 89),
	DWARF_WEED("Dwarf weed", PatchImplementation.HERB, 267, 20, 4, 96),
	TORSTOL("Torstol", PatchImplementation.HERB, 269, 20, 4, 103),
	GOUTWEED("Goutweed", PatchImplementation.HERB, 3261, 20, 4, 192),
	SPIRIT_WEED("Spirit weed", PatchImplementation.HERB, 12172, 20, 4, 204),
	FELLSTALK("Fellstalk", PatchImplementation.HERB, 21706, 20, 4, 110),
	ANYHERB("Any herb", PatchImplementation.HERB, 249, 20, 4, -1),

	// Special
	BELLADONNA("Belladonna", PatchImplementation.BELLADONNA, 2398, 80, 4, 4),
	MUSHROOM("Mushroom", PatchImplementation.MUSHROOM, 6004, 30, 6, 4, 0, 6),
	MORCHELLA("Morchella", PatchImplementation.MUSHROOM, 21702, 30, 6, 26, 0, 9),
	CACTUS("Cactus", PatchImplementation.CACTUS, 6016, 60, 7, 8, 60, 4),
	EVIL_TURNIP("Evil turnip", PatchImplementation.EVIL_TURNIP, 12134, 5, 1, 4),
	CALQUAT("Calquat", PatchImplementation.CALQUAT, 5980, 160, 8, 4, 40, 7),
	SPIRIT_TREE("Spirit tree", PatchImplementation.SPIRIT_TREE, 5375, 295, 12, 8),

	// Compost bins (the server's CompostBin)
	COMPOST("Compost", PatchImplementation.COMPOST, 6032, 50, 1, 0, 0, 15),
	SUPERCOMPOST("Supercompost", PatchImplementation.COMPOST, 6034, 50, 1, 0, 0, 15),
	ROTTEN_TOMATO("Rotten tomato", PatchImplementation.COMPOST, 2518, 50, 1, 0, 0, 15);

	Produce(String name, PatchImplementation patchImplementation, int itemID, int tickrate, int growthStages, int value)
	{
		this(name, patchImplementation, itemID, tickrate, growthStages, value, 0, 1);
	}

	/** The name shown. */
	private final String name;
	/** The patch it grows in. */
	private final PatchImplementation patchImplementation;
	/** Its icon. */
	private final int itemID;
	/** Minutes a growing stage takes at 1x (the server's PatchType.stageGrowthTime). */
	private final int tickrate;
	/** The server's Plantable.stages: growth steps from planted to grown. */
	private final int growthStages;
	/** The server's Plantable.value: the varbit value of the crop just planted. */
	private final int value;
	/** Minutes a grown crop takes to refill one (fruit, berries, spines), 0 where it doesn't. */
	private final int regrowTickrate;
	/** How many states a grown crop shows while it refills (none to full), 1 where it doesn't. */
	private final int harvestStages;

	/** The growing states and the grown one, as RuneLite's Produce.getStages. */
	public int getStages()
	{
		return growthStages + 1;
	}
}
