/*
 * Copyright (c) 2018, Joris K <kjorisje@gmail.com>
 * Copyright (c) 2018, Lasse <cronick@zytex.dk>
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
package net.runelite.client.plugins.cooking;

import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;

class CookingSession
{
	// academy: when the first food of the session was cooked, for its rate
	private Instant firstCooked;
	private int firstBatch;
	@Getter(AccessLevel.PACKAGE)
	private Instant lastCookingAction;
	@Getter(AccessLevel.PACKAGE)
	private int cookAmount;
	@Getter(AccessLevel.PACKAGE)
	private int burnAmount;

	void updateLastCookingAction()
	{
		this.lastCookingAction = Instant.now();
	}

	void increaseCookAmount(Instant now)
	{
		cooked(1, now);
	}

	void cooked(int amount, Instant now)
	{
		if (amount <= 0) return;
		if (firstCooked == null)
		{
			firstCooked = now;
			firstBatch = amount;
		}
		cookAmount += amount;
	}

	void increaseBurnAmount()
	{
		this.burnAmount++;
	}

	double getBurntPercentage()
	{
		return ((double) getBurnAmount() / (getCookAmount() + getBurnAmount())) * 100;
	}

	/** academy: food cooked an hour since the session began (RuneLite took the rate from its XP tracker service). */
	int perHour()
	{
		return perHour(Instant.now());
	}

	/**
	 * academy: the food cooked after the first batch over the time since it, as the fishing counter's (0 until there is a
	 * second). Counting the first over the moments since it showed millions an hour after one cook.
	 */
	int perHour(Instant now)
	{
		long ms = firstCooked == null ? 0 : Duration.between(firstCooked, now).toMillis();
		return ms <= 0 || cookAmount == firstBatch ? 0 : (int) ((cookAmount - firstBatch) * 3_600_000L / ms);
	}
}
