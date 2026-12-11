/*
 * Copyright (c) 2018, Seth <https://github.com/sethtroll>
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
package net.runelite.client.plugins.cannon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.Getter;
import net.runelite.api.coords.WorldPoint;

/**
 * academy: RuneLite's spots in places 530 has. Cut, as OSRS-only: Zeah and Kebos (x below 1900), the Stronghold Slayer
 * Cave, the Wilderness Slayer Cave and revenant caves (OSRS's wilderness dungeons around 3150-3450, 10050-10210), Scorpia's
 * lair, the smoke devil and Myths' Guild dungeons, Prifddinas, Darkmeyer and the elder chaos druids.
 */
enum CannonSpots
{
	BANDIT(new WorldPoint(3037, 3700, 0)),
	BEAR(new WorldPoint(3113, 3672, 0)),
	BLACK_DEMONS(new WorldPoint(2859, 9778, 0), new WorldPoint(2841, 9791, 0), new WorldPoint(3089, 9960, 0)),
	BLACK_KNIGHTS(new WorldPoint(2906, 9685, 0), new WorldPoint(3053, 3852, 0)),
	BRINE_RAT(new WorldPoint(2707, 10132, 0)),
	CAVE_HORROR(new WorldPoint(3785, 9460, 0)),
	DAGGANOTH(new WorldPoint(2524, 10020, 0), new WorldPoint(2478, 10443, 0), new WorldPoint(2420, 10425, 0)),
	DARK_BEAST(new WorldPoint(1992, 4655, 0)),
	DARK_WARRIOR(new WorldPoint(3030, 3632, 0)),
	DUST_DEVIL(new WorldPoint(3218, 9366, 0)),
	EARTH_WARRIOR(new WorldPoint(3120, 9987, 0)),
	FIRE_GIANTS(new WorldPoint(3047, 10340, 0)),
	HELLHOUNDS(new WorldPoint(2783, 9686, 0)),
	HILL_GIANT(new WorldPoint(3044, 10318, 0)),
	ICE_WARRIOR(new WorldPoint(2955, 3876, 0)),
	KALPHITE(new WorldPoint(3307, 9528, 0)),
	LESSER_DEMON(new WorldPoint(2838, 9559, 0)),
	MAGIC_AXE(new WorldPoint(3190, 3960, 0)),
	MAMMOTH(new WorldPoint(3168, 3595, 0)),
	MINIONS_OF_SCARABAS(new WorldPoint(3297, 9252, 0)),
	MOSS_GIANT(new WorldPoint(3159, 9903, 0)),
	ROGUE(new WorldPoint(3285, 3930, 0)),
	SKELETON(new WorldPoint(3017, 3589, 0)),
	SPIDER(new WorldPoint(3169, 3886, 0)),
	SUQAHS(new WorldPoint(2114, 3943, 0)),
	TROLLS(new WorldPoint(2401, 3856, 0)),
	ZOMBIE(new WorldPoint(3172, 3677, 0));

	@Getter
	private static final List<WorldPoint> cannonSpots = new ArrayList<>();

	static
	{
		for (CannonSpots cannonSpot : values())
		{
			cannonSpots.addAll(Arrays.asList(cannonSpot.spots));
		}
	}

	private final WorldPoint[] spots;

	CannonSpots(WorldPoint... spots)
	{
		this.spots = spots;
	}
}
