/*
 * Copyright (c) 2018, Jacob M <https://github.com/jacoblairm>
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

import java.time.Duration;
import java.time.Instant;
import net.runelite.api.Constants;

/** A round's clock and, in it, its wave's: by the wall clock, and counted in game ticks. */
class Timer
{
	private final Instant roundStartTime;
	private int ticks;
	private Instant waveStartTime;
	private int waveTickStart;
	private Instant callTime;

	Timer(Instant now)
	{
		this.roundStartTime = now;
		setWaveStartTime(now);
	}

	static String formatTime(long millis, TimeUnits units)
	{
		final long seconds = millis / 1000, hours = seconds / 3600, minutes = seconds / 60 % 60;
		if (hours > 0)
		{
			return String.format("%02d:%02d", hours, minutes);
		}
		final String time = String.format("%d:%02d", minutes, seconds % 60);
		return units == TimeUnits.SECONDS ? time : time + "." + millis % 1000 / 100;
	}

	void setWaveStartTime(Instant now)
	{
		waveStartTime = now;
		waveTickStart = ticks;
		callTime = now;
	}

	/** The calls have just changed. */
	void setCallTime(Instant now)
	{
		callTime = now;
	}

	void onGameTick()
	{
		ticks++;
	}

	/** Seconds until the calls change again: every 30 from the wave's start, set right by each change. */
	int getTimeUntilCallChange(Instant now)
	{
		return 30 - (int) (Duration.between(callTime, now).getSeconds() % 30);
	}

	private long waveMillis(Instant now, TimeUnits units)
	{
		return units == TimeUnits.TICKS ? (long) (ticks - waveTickStart) * Constants.GAME_TICK_LENGTH
			: Duration.between(waveStartTime, now).toMillis();
	}

	/** Seconds into the wave. */
	float getWaveTime(Instant now, TimeUnits units)
	{
		return waveMillis(now, units) / 1000f;
	}

	String getWaveTimeFormatted(Instant now, TimeUnits units)
	{
		return formatTime(waveMillis(now, units), units);
	}

	String getRoundTimeFormatted(Instant now, TimeUnits units)
	{
		return formatTime(units == TimeUnits.TICKS ? (long) ticks * Constants.GAME_TICK_LENGTH
			: Duration.between(roundStartTime, now).toMillis(), units);
	}
}
