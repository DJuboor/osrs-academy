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
package net.runelite.client.plugins.fishing;

import com.google.common.collect.ImmutableMap;
import java.util.Map;
import lombok.Getter;

/**
 * academy: RuneLite's FishingSpot (net.runelite.client.game) with this world's spots: the NPC ids of the server's
 * FishingSpot enum (content.global.skill.fishing) and its barbarian spot (2722), and 530 item ids for the icons.
 * OSRS-only spots (minnows, anglerfish, harpoonfish, infernal and sacred eels, dark crabs) are cut.
 */
@Getter
enum FishingSpot
{
	// the server's NET_BAIT
	SHRIMP("Shrimp, Anchovies, Sardine, Herring", 317,
		952, 316, 319, 320, 323, 325, 326, 327, 330, 332, 404, 1331, 2724, 4908, 7045
	),
	// the server's CAGE_HARPOON
	LOBSTER("Lobster, Swordfish, Tuna", 377,
		312, 321, 324, 333, 405, 1332, 1399, 3804, 5470, 7046
	),
	// the server's NET_HARPOON (big net: mackerel, cod, bass)
	SHARK("Shark, Bass", 383,
		313, 322, 334, 406, 1191, 1333, 1405, 1406, 3574, 3575, 5471, 7044
	),
	// the server's HARPOON_NET
	MONKFISH("Monkfish", 7944,
		3848, 3849
	),
	// the server's LURE_BAIT
	SALMON("Salmon, Trout, Pike", 331,
		309, 310, 311, 314, 315, 317, 318, 328, 329, 331, 403, 927, 1189, 1190, 3019
	),
	// the server's CAGE
	CRAYFISH("Crayfish", 13435,
		6267, 6996, 7862, 7863, 7864
	),
	// the server's BAIT_EELS
	LAVA_EEL("Lava eel", 2148,
		800
	),
	// the server's barbarian fishing (Otto's Grotto)
	BARB_FISH("Sturgeon, Salmon, Trout", 11332,
		2722
	),
	// the server's SPOT_KARAMBWAN
	KARAMBWAN("Karambwan", 3142,
		1177
	),
	// the server's SPOT_KBWANJI
	KARAMBWANJI("Karambwanji", 3150,
		1174
	),
	// the server's SPOT_LUMDSWAMP
	CAVE_EEL("Frog spawn, Cave eel", 5001,
		2067, 2068
	),
	// the server's SPOT_MORTMYRE
	SLIMY_EEL("Slimy eel", 3379,
		5748, 5749
	);

	private static final Map<Integer, FishingSpot> SPOTS;

	private final String name;
	private final int fishSpriteId;
	private final int[] ids;

	static
	{
		ImmutableMap.Builder<Integer, FishingSpot> builder = new ImmutableMap.Builder<>();

		for (FishingSpot spot : values())
		{
			for (int spotId : spot.getIds())
			{
				builder.put(spotId, spot);
			}
		}

		SPOTS = builder.build();
	}

	FishingSpot(String spot, int fishSpriteId, int... ids)
	{
		this.name = spot;
		this.fishSpriteId = fishSpriteId;
		this.ids = ids;
	}

	static FishingSpot findSpot(int id)
	{
		return SPOTS.get(id);
	}
}
