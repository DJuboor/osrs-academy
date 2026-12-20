/*
 * Copyright (c) 2019 Abex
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

import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import lombok.Getter;
import net.runelite.client.plugins.timetracking.Tab;

/**
 * academy: a kind of patch and what its varbit's values mean. RuneLite writes each value out by hand from OSRS's cache;
 * here each kind's table is made from the server's own encoding (content.skill.farming.Patch: updateBit and the
 * disease and death values, HealthChecker, FruitTreeChopper, CropHarvester, CompostBin.updateBit), crop by crop and
 * stage by stage, so a value reads exactly as the server wrote it. Where two writes give one value the first kept
 * here wins (a diseased Fellstalk shows the diseased Guam the server sends for it). Weeds (0 to 3) are every patch's.
 */
@Getter
public enum PatchImplementation
{
	MUSHROOM(Tab.SPECIAL, "", false),
	ALLOTMENT(Tab.ALLOTMENT, "", false),
	HERB(Tab.HERB, "", false),
	FLOWER(Tab.FLOWER, "", false),
	BUSH(Tab.BUSH, "", true),
	FRUIT_TREE(Tab.FRUIT_TREE, "", true),
	HOPS(Tab.HOPS, "", false),
	TREE(Tab.TREE, "", true),
	SPIRIT_TREE(Tab.TREE, "Spirit Trees", true),
	BELLADONNA(Tab.SPECIAL, "Belladonna", false),
	CACTUS(Tab.SPECIAL, "Cactus", true),
	EVIL_TURNIP(Tab.SPECIAL, "Evil Turnip", false),
	CALQUAT(Tab.FRUIT_TREE, "Calquat", true),
	COMPOST(Tab.SPECIAL, "Compost Bin", false);

	private final Tab tab;

	private final String name;

	private final boolean healthCheckRequired;

	@Getter(lombok.AccessLevel.NONE)
	private Map<Integer, PatchState> states;

	PatchImplementation(Tab tab, String name, boolean healthCheckRequired)
	{
		this.tab = tab;
		this.name = name;
		this.healthCheckRequired = healthCheckRequired;
	}

	/** What a value of this patch's varbit shows, or null for a value the server never writes here. */
	@Nullable
	PatchState forVarbitValue(int value)
	{
		return table().get(value);
	}

	/** Every value the server writes for this kind of patch, with what it shows. */
	Map<Integer, PatchState> table()
	{
		if (states == null)
		{
			Map<Integer, PatchState> m = new HashMap<>();
			if (this == COMPOST)
			{
				compost(m);
			}
			else
			{
				for (int v = 0; v <= 3; v++)
				{
					m.put(v, new PatchState(Produce.WEEDS, CropState.GROWING, 3 - v)); // full weeds 0, raked 3
				}
				for (Produce p : Produce.values())
				{
					if (p.getPatchImplementation() == this && p.getValue() >= 0)
					{
						crop(m, p);
					}
				}
			}
			states = m;
		}
		return states;
	}

	private static void put(Map<Integer, PatchState> m, int value, Produce p, CropState state, int stage)
	{
		m.putIfAbsent(value, new PatchState(p, state, stage));
	}

	private void crop(Map<Integer, PatchState> m, Produce p)
	{
		final int b = p.getValue();
		final int n = p.getGrowthStages();
		if (p == Produce.SCARECROW)
		{
			// planted at 36 and counted down to 33 (Patch.grow), then it stands
			for (int s = 0; s < 3; s++)
			{
				put(m, 36 - s, p, CropState.GROWING, s);
			}
			put(m, 33, p, CropState.HARVESTABLE, 0);
			return;
		}
		// growing: the value planted plus the stage (Patch.getUnmodifiedValue)
		for (int s = 0; s < n; s++)
		{
			put(m, b + s, p, CropState.GROWING, s);
		}
		switch (this)
		{
			case ALLOTMENT:
			case FLOWER:
			case HOPS:
				put(m, b + n, p, CropState.HARVESTABLE, 0);
				for (int s = 0; s < n; s++)
				{
					put(m, (b + s) | 0x40, p, CropState.GROWING, s); // watered
				}
				for (int s = 1; s < n; s++)
				{
					put(m, (b + s) | 0x80, p, CropState.DISEASED, s);
					put(m, (b + s) | 0xC0, p, CropState.DEAD, s);
				}
				break;
			case HERB:
				put(m, b + n, p, CropState.HARVESTABLE, 0);
				for (int s = 1; s < n; s++)
				{
					put(m, herbDiseased(p, s), p, CropState.DISEASED, s);
					put(m, p == Produce.GOUTWEED ? 201 + s - 1 : 170 + s - 1, p == Produce.GOUTWEED ? p : Produce.ANYHERB, CropState.DEAD, s);
				}
				break;
			case TREE:
				put(m, b + n, p, CropState.HARVESTABLE, 0); // check its health
				put(m, b + n + 1, p, CropState.HARVESTABLE, 0); // to chop
				put(m, b + n + 2, p, CropState.GROWING, 0); // the stump grows back (Patch.regrowIfTreeStump)
				for (int s = 1; s < n; s++)
				{
					put(m, (b + s) | 0x40, p, CropState.DISEASED, s);
					put(m, (b + s) | 0xC0, p, CropState.DEAD, s); // dead keeps the diseased bit it had
					put(m, (b + s) | 0x80, p, CropState.DEAD, s);
				}
				break;
			case FRUIT_TREE:
				refills(m, p, b + n);
				put(m, b + n + 20, p, CropState.HARVESTABLE, p.getHarvestStages() - 1); // check its health (full after)
				put(m, b + n + 19, p, CropState.HARVESTABLE, 0); // chopped down (FruitTreeChopper)
				sick(m, p, 12, 18);
				break;
			case BUSH:
				refills(m, p, b + n);
				put(m, 250 + (p.ordinal() - Produce.REDBERRIES.ordinal()), p, CropState.HARVESTABLE, p.getHarvestStages() - 1);
				if (p == Produce.POISON_IVY)
				{
					sick(m, p, 12, 20);
				}
				else
				{
					boolean low = p == Produce.REDBERRIES || p == Produce.CADAVABERRIES;
					sick(m, p, low ? 65 : 64, low || p == Produce.WHITEBERRIES ? 129 : 128);
				}
				break;
			case SPIRIT_TREE:
				put(m, b + n, p, CropState.HARVESTABLE, 0);
				put(m, b + n + 24, p, CropState.HARVESTABLE, 0); // check its health
				sick(m, p, 12, 24);
				break;
			case BELLADONNA:
				put(m, b + n, p, CropState.HARVESTABLE, 0);
				sick(m, p, 4, 7);
				break;
			case MUSHROOM:
				// each pick moves it on one (CropHarvester) until the last empties the patch
				for (int k = 0; k < p.getHarvestStages(); k++)
				{
					put(m, b + n + k, p, CropState.HARVESTABLE, p.getHarvestStages() - 1 - k); // picks left
				}
				if (p == Produce.MORCHELLA)
				{
					sick(m, p, 14, 19);
				}
				else
				{
					sick(m, p, 11, 16);
				}
				break;
			case CACTUS:
				refills(m, p, b + n);
				put(m, 31, p, CropState.HARVESTABLE, p.getHarvestStages() - 1); // check its health
				sick(m, p, 10, 16);
				break;
			case CALQUAT:
				refills(m, p, b + n);
				put(m, 34, p, CropState.HARVESTABLE, p.getHarvestStages() - 1); // check its health
				sick(m, p, 14, 21);
				break;
			case EVIL_TURNIP:
				put(m, b + n, p, CropState.HARVESTABLE, 0);
				break;
			default:
				break;
		}
	}

	/** A grown crop that refills: none at grown, one more each regrowth up to full. */
	private static void refills(Map<Integer, PatchState> m, Produce p, int grown)
	{
		for (int k = 0; k < p.getHarvestStages(); k++)
		{
			put(m, grown + k, p, CropState.HARVESTABLE, k);
		}
	}

	/** Diseased and dead as the value planted plus the stage plus an offset (Patch's get...DiseaseValue, get...DeathValue). */
	private static void sick(Map<Integer, PatchState> m, Produce p, int diseased, int dead)
	{
		for (int s = 1; s < p.getGrowthStages(); s++)
		{
			put(m, p.getValue() + s + diseased, p, CropState.DISEASED, s);
			put(m, p.getValue() + s + dead, p, CropState.DEAD, s);
		}
	}

	/** Patch.getHerbDiseaseValue. */
	private static int herbDiseased(Produce p, int s)
	{
		if (p == Produce.FELLSTALK)
		{
			return 128 + s - 1;
		}
		if (p.getValue() <= 103)
		{
			return 128 + (p.ordinal() - Produce.GUAM.ordinal()) * 3 + s - 1;
		}
		if (p == Produce.SPIRIT_WEED)
		{
			return 211 + s - 1;
		}
		return 198 + s - 1;
	}

	/**
	 * CompostBin.updateBit: the count of buckets in while filling (+0x80 all tomatoes), 0x40 shut and rotting, 14 or 15
	 * when done (+0x20 supercompost, +0x80 rotten tomatoes). Done compost of 14 or 15 reads as a bin still filling: the
	 * tracker tells them apart by the bin having been shut before (FarmingTracker).
	 */
	private static void compost(Map<Integer, PatchState> m)
	{
		m.put(0, new PatchState(Produce.COMPOST, CropState.EMPTY, 0));
		for (int k = 1; k <= 15; k++)
		{
			m.put(k, new PatchState(Produce.COMPOST, CropState.FILLING, k - 1));
			m.put(k | 0x80, new PatchState(Produce.ROTTEN_TOMATO, CropState.FILLING, k - 1));
		}
		m.put(0x40, new PatchState(Produce.COMPOST, CropState.GROWING, 0));
		m.put(14 | 0x20, new PatchState(Produce.SUPERCOMPOST, CropState.HARVESTABLE, 13));
		m.put(15 | 0x20, new PatchState(Produce.SUPERCOMPOST, CropState.HARVESTABLE, 14));
	}

	/** The state a compost bin's value shows once it has been shut: its compost is done. */
	@Nullable
	static PatchState doneCompost(int value)
	{
		switch (value)
		{
			case 14:
			case 15:
				return new PatchState(Produce.COMPOST, CropState.HARVESTABLE, value - 1);
			case 14 | 0x80:
			case 15 | 0x80:
				return new PatchState(Produce.ROTTEN_TOMATO, CropState.HARVESTABLE, (value & 0x7F) - 1);
			default:
				return null;
		}
	}
}
