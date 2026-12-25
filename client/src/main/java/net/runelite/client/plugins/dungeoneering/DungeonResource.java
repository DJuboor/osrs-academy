package net.runelite.client.plugins.dungeoneering;

import java.util.HashMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;

/**
 * academy: what a Daemonheim floor's rocks, trees, textiles and fishing spots give: the server's Resource
 * (Resources.kt), each in ten tiers. The locs are ours (server/data/dungeoneering/locs.txt and themes.txt): the first
 * tier's in each theme (Frozen, Abandoned, Furnished, Occult, Warped), the next tier {@link #step} on; a spent one is
 * another loc. The item is the first tier's, the next two on. A thieves' chest has one loc for every tier, so the
 * client cannot tell its level.
 */
@Getter(AccessLevel.PACKAGE)
enum DungeonResource
{
	ORE(19030, 2, 100, 64144, 47753, 49620, 51664, 53802),
	TREE(19082, 2, 150, 64164, 47733, 49600, 51644, 53782),
	TEXTILE(18848, 2, 100, 64184, 47773, 49640, 51684, 53822),
	// one water for every theme
	FISH(19197, 1, 40, 65000);

	static final int TIERS = 10;

	private static final Map<Integer, Integer> ITEMS = new HashMap<>();
	private static final Map<Integer, DungeonResource> KINDS = new HashMap<>();

	private final int item;
	private final int step;
	/** How far over the ground its icon is drawn. */
	private final int height;
	private final int[] locs;

	DungeonResource(int item, int step, int height, int first, int... themes)
	{
		this.item = item;
		this.step = step;
		this.height = height;
		this.locs = new int[themes.length + 1];
		this.locs[0] = first;
		System.arraycopy(themes, 0, this.locs, 1, themes.length);
	}

	static
	{
		for (DungeonResource kind : values())
		{
			for (int loc : kind.locs)
			{
				for (int tier = 0; tier < TIERS; tier++)
				{
					ITEMS.put(loc + kind.step * tier, kind.item + 2 * tier);
					KINDS.put(loc + kind.step * tier, kind);
				}
			}
		}
	}

	/** The kind of resource loc {@code id} is, or null for any other loc (a spent one too). */
	static DungeonResource of(int id)
	{
		return KINDS.get(id);
	}

	/** The item loc {@code id} gives, or -1 for a loc that is no resource. */
	static int itemOf(int id)
	{
		return ITEMS.getOrDefault(id, -1);
	}
}
