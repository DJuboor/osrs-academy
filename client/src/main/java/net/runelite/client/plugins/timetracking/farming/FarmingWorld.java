/*
 * Copyright (c) 2018, NotFoxtrot <https://github.com/NotFoxtrot>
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
package net.runelite.client.plugins.timetracking.farming;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.inject.Singleton;
import lombok.Getter;
import net.runelite.client.plugins.timetracking.Tab;

/**
 * academy: this world's patches and compost bins (the server's FarmingPatch and CompostBins), by place. The last
 * number of each patch is its place in the server's FarmingPatch list (FarmingTrackerVarps packs compost and
 * protection in that order; RooscapeFarmingTest checks the list against it).
 */
@Singleton
public class FarmingWorld
{
	@Getter
	private final List<FarmingRegion> regions = new ArrayList<>();

	@Getter
	private final Map<Tab, Set<FarmingPatch>> tabs;

	private final Comparator<FarmingPatch> tabSorter = Comparator
		.comparing(FarmingPatch::getImplementation)
		.thenComparing((FarmingPatch p) -> p.getRegion().getName())
		.thenComparing(FarmingPatch::getName);

	public FarmingWorld()
	{
		add(new FarmingRegion("Al Kharid", false,
			new FarmingPatch("", 744, PatchImplementation.CACTUS, 42)));
		add(new FarmingRegion("Ardougne", false,
			new FarmingPatch("North", 712, PatchImplementation.ALLOTMENT, 5),
			new FarmingPatch("South", 713, PatchImplementation.ALLOTMENT, 4),
			new FarmingPatch("", 730, PatchImplementation.FLOWER, 16),
			new FarmingPatch("", 782, PatchImplementation.HERB, 11),
			new FarmingPatch("", 743, PatchImplementation.COMPOST, -1),
			new FarmingPatch("", 735, PatchImplementation.BUSH, 35)));
		add(new FarmingRegion("Brimhaven", false,
			new FarmingPatch("", 706, PatchImplementation.FRUIT_TREE, 27),
			new FarmingPatch("", 724, PatchImplementation.SPIRIT_TREE, 39)));
		add(new FarmingRegion("Canifis", false,
			new FarmingPatch("", 746, PatchImplementation.MUSHROOM, 41)));
		add(new FarmingRegion("Catherby", false,
			new FarmingPatch("North", 710, PatchImplementation.ALLOTMENT, 2),
			new FarmingPatch("South", 711, PatchImplementation.ALLOTMENT, 3),
			new FarmingPatch("", 729, PatchImplementation.FLOWER, 15),
			new FarmingPatch("", 781, PatchImplementation.HERB, 9),
			new FarmingPatch("", 741, PatchImplementation.COMPOST, -1),
			new FarmingPatch("", 707, PatchImplementation.FRUIT_TREE, 25)));
		add(new FarmingRegion("Champions' Guild", true,
			new FarmingPatch("", 732, PatchImplementation.BUSH, 33)));
		add(new FarmingRegion("Draynor Manor", false,
			new FarmingPatch("", 748, PatchImplementation.BELLADONNA, 40)));
		add(new FarmingRegion("Draynor Village", false,
			new FarmingPatch("", 4291, PatchImplementation.EVIL_TURNIP, 43)));
		add(new FarmingRegion("Entrana", false,
			new FarmingPatch("", 717, PatchImplementation.HOPS, 29)));
		add(new FarmingRegion("Etceteria", false,
			new FarmingPatch("", 734, PatchImplementation.BUSH, 36),
			new FarmingPatch("", 722, PatchImplementation.SPIRIT_TREE, 37)));
		add(new FarmingRegion("Falador", false,
			new FarmingPatch("North West", 708, PatchImplementation.ALLOTMENT, 0),
			new FarmingPatch("South East", 709, PatchImplementation.ALLOTMENT, 1),
			new FarmingPatch("", 728, PatchImplementation.FLOWER, 14),
			new FarmingPatch("", 780, PatchImplementation.HERB, 10),
			new FarmingPatch("", 740, PatchImplementation.COMPOST, -1),
			new FarmingPatch("", 701, PatchImplementation.TREE, 19)));
		add(new FarmingRegion("Gnome Stronghold", true,
			new FarmingPatch("", 2953, PatchImplementation.TREE, 21),
			new FarmingPatch("", 704, PatchImplementation.FRUIT_TREE, 24)));
		add(new FarmingRegion("Harmony Island", false,
			new FarmingPatch("", 3402, PatchImplementation.ALLOTMENT, 8)));
		add(new FarmingRegion("Lletya", false,
			new FarmingPatch("", 4317, PatchImplementation.FRUIT_TREE, 28)));
		add(new FarmingRegion("Lumbridge", false,
			new FarmingPatch("", 718, PatchImplementation.HOPS, 30),
			new FarmingPatch("", 703, PatchImplementation.TREE, 22)));
		add(new FarmingRegion("Port Phasmatys", false,
			new FarmingPatch("North West", 714, PatchImplementation.ALLOTMENT, 6),
			new FarmingPatch("South East", 715, PatchImplementation.ALLOTMENT, 7),
			new FarmingPatch("", 731, PatchImplementation.FLOWER, 17),
			new FarmingPatch("", 783, PatchImplementation.HERB, 12),
			new FarmingPatch("", 742, PatchImplementation.COMPOST, -1)));
		add(new FarmingRegion("Port Sarim", false,
			new FarmingPatch("", 720, PatchImplementation.SPIRIT_TREE, 38)));
		add(new FarmingRegion("Rimmington", false,
			new FarmingPatch("", 733, PatchImplementation.BUSH, 34)));
		add(new FarmingRegion("Seers' Village", false,
			new FarmingPatch("", 719, PatchImplementation.HOPS, 31)));
		add(new FarmingRegion("Tai Bwo Wannai", false,
			new FarmingPatch("", 726, PatchImplementation.CALQUAT, 44)));
		add(new FarmingRegion("Taverley", false,
			new FarmingPatch("", 700, PatchImplementation.TREE, 20)));
		add(new FarmingRegion("Tree Gnome Village", false,
			new FarmingPatch("", 705, PatchImplementation.FRUIT_TREE, 26)));
		add(new FarmingRegion("Troll Stronghold", true,
			new FarmingPatch("", 2788, PatchImplementation.HERB, 13)));
		add(new FarmingRegion("Varrock", false,
			new FarmingPatch("", 702, PatchImplementation.TREE, 23)));
		add(new FarmingRegion("Wilderness", true,
			new FarmingPatch("", 5067, PatchImplementation.FLOWER, 18)));
		add(new FarmingRegion("Yanille", false,
			new FarmingPatch("", 716, PatchImplementation.HOPS, 32)));

		Map<Tab, Set<FarmingPatch>> byTab = new EnumMap<>(Tab.class);
		for (FarmingRegion region : regions)
		{
			for (FarmingPatch patch : region.getPatches())
			{
				byTab.computeIfAbsent(patch.getImplementation().getTab(), k -> new TreeSet<>(tabSorter)).add(patch);
			}
		}
		for (Map.Entry<Tab, Set<FarmingPatch>> e : byTab.entrySet())
		{
			e.setValue(Collections.unmodifiableSet(e.getValue()));
		}
		tabs = Collections.unmodifiableMap(byTab);
	}

	private void add(FarmingRegion region)
	{
		regions.add(region);
	}

	/** Every patch and bin. */
	public List<FarmingPatch> getPatches()
	{
		List<FarmingPatch> all = new ArrayList<>();
		for (FarmingRegion region : regions)
		{
			Collections.addAll(all, region.getPatches());
		}
		return all;
	}
}
