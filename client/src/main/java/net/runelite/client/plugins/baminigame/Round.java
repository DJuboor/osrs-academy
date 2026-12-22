/*
 * Copyright (c) 2020, BegOsrs <https://github.com/begosrs>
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
package net.runelite.client.plugins.baminigame;

import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The waves won one after another, from the first one played to the queen. */
@Getter(AccessLevel.PACKAGE)
@RequiredArgsConstructor
class Round extends PointsCount
{
	static final int STARTING_WAVE = 1;
	static final int ENDING_WAVE = 10;

	private final int startingWave;
	private final Timer timer;
	private final List<Wave> waves = new ArrayList<>();

	@Override
	void addWave(Wave wave, RolePointsTrackingMode trackingMode)
	{
		super.addWave(wave, trackingMode);
		waves.add(wave);
	}

	/** The wave that goes on with this round; any other starts a new one. */
	int getNextWave()
	{
		return startingWave + waves.size();
	}

	int getCollectedEggsCount(int currentWaveCollectedEggs)
	{
		return currentWaveCollectedEggs + waves.stream().mapToInt(Wave::getCollectedEggsCount).sum();
	}

	int getHpHealed(int currentWaveHpHealed)
	{
		return currentWaveHpHealed + waves.stream().mapToInt(Wave::getHpHealed).sum();
	}

	boolean isComplete()
	{
		return getNextWave() > ENDING_WAVE;
	}

	String getRoundPointsMessage(boolean colorful)
	{
		return Wave.pointsMessage(getRolesPoints(), colorful);
	}

	String getRoundSummaryMessage(boolean colorful)
	{
		int[] amounts = new int[5], points = new int[5];
		for (Wave wave : waves)
		{
			for (int i = 0; i < amounts.length; i++)
			{
				amounts[i] += wave.getAmounts()[i];
				points[i] += wave.getPoints()[i];
			}
		}
		return Wave.summaryMessage(amounts, points, colorful);
	}
}
