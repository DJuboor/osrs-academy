/*
 * Copyright (c) 2016-2018, Seth <Sethtroll3@gmail.com>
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
package net.runelite.client.plugins.runecraft;

import com.google.common.collect.ImmutableMap;
import java.util.Map;
import java.util.function.Predicate;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * academy: the abyss's inner ring rifts in 530 (the server's Altar enum: locs 7129 to 7141, OSRS has other ids) and
 * their runes. The soul rift is there though the world leads it nowhere yet.
 */
@AllArgsConstructor
enum AbyssRifts
{
	AIR_RIFT(7139, 556, RunecraftConfig::showAir),
	BLOOD_RIFT(7141, 565, RunecraftConfig::showBlood),
	BODY_RIFT(7131, 559, RunecraftConfig::showBody),
	CHAOS_RIFT(7134, 562, RunecraftConfig::showChaos),
	COSMIC_RIFT(7132, 564, RunecraftConfig::showCosmic),
	DEATH_RIFT(7136, 560, RunecraftConfig::showDeath),
	EARTH_RIFT(7130, 557, RunecraftConfig::showEarth),
	FIRE_RIFT(7129, 554, RunecraftConfig::showFire),
	LAW_RIFT(7135, 563, RunecraftConfig::showLaw),
	MIND_RIFT(7140, 558, RunecraftConfig::showMind),
	NATURE_RIFT(7133, 561, RunecraftConfig::showNature),
	SOUL_RIFT(7138, 566, RunecraftConfig::showSoul),
	WATER_RIFT(7137, 555, RunecraftConfig::showWater);

	@Getter
	private final int objectId;

	@Getter
	private final int itemId;

	@Getter
	private final Predicate<RunecraftConfig> configEnabled;

	private static final Map<Integer, AbyssRifts> rifts;

	static
	{
		ImmutableMap.Builder<Integer, AbyssRifts> builder = new ImmutableMap.Builder<>();

		for (AbyssRifts s : values())
		{
			builder.put(s.getObjectId(), s);
		}

		rifts = builder.build();
	}

	static AbyssRifts getRift(int id)
	{
		return rifts.get(id);
	}
}
