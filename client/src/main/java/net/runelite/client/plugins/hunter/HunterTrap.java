/*
 * Copyright (c) 2017, Robin Weymans <Robin.weymans@gmail.com>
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
package net.runelite.client.plugins.hunter;

import java.time.Duration;
import java.time.Instant;
import lombok.Getter;
import net.runelite.api.Constants;
import net.runelite.api.coords.WorldPoint;

/**
 * Wrapper class for the loc that represents a hunter trap.
 *
 * academy: the timer runs as the world's does (TrapWrapper, TrapSetting): 100 ticks from the laying, 4 more once a
 * creature tries it, 100 again from a catch. A failed catch gives no new minute, where RuneLite starts one.
 */
class HunterTrap
{
	/**
	 * A hunter trap stays up 100 ticks (1 minute) before collapsing.
	 */
	static Duration trapTime()
	{
		return Duration.ofMillis(100L * Constants.GAME_TICK_LENGTH);
	}

	/**
	 * academy: what the world adds to a trap's time when a creature walks into it.
	 */
	static Duration attemptTime()
	{
		return Duration.ofMillis(4L * Constants.GAME_TICK_LENGTH);
	}

	/**
	 * When the trap was placed.
	 */
	@Getter
	private Instant placedOn;

	/**
	 * The state of the trap.
	 */
	@Getter
	private State state = State.OPEN;

	/**
	 * Where the timer is drawn (a net trap's net, beside its tree).
	 */
	@Getter
	private final WorldPoint worldLocation;

	/**
	 * The states a trap can be in.
	 */
	enum State
	{
		/**
		 * A laid out trap.
		 */
		OPEN,
		/**
		 * A trap that is empty.
		 */
		EMPTY,
		/**
		 * A trap that caught something.
		 */
		FULL,
		/**
		 * A trap that is closing.
		 */
		TRANSITION
	}

	HunterTrap(WorldPoint worldLocation, Instant now)
	{
		this.worldLocation = worldLocation;
		this.placedOn = now;
	}

	/**
	 * academy: the state its loc shows now; the timer follows the world's.
	 */
	void setState(State next, Instant now)
	{
		if (next == state)
		{
			return;
		}
		if (next == State.FULL)
		{
			placedOn = now;
		}
		else if (state == State.OPEN)
		{
			placedOn = placedOn.plus(attemptTime());
		}
		state = next;
	}

	/**
	 * Calculates how much time is left before the trap is collapsing.
	 *
	 * @return Value between 0 and 1. 0 means the trap was laid moments ago.
	 * 1 is a trap that's about to collapse.
	 */
	public double getTrapTimeRelative()
	{
		return getTrapTimeRelative(Instant.now());
	}

	double getTrapTimeRelative(Instant now)
	{
		double relative = (double) Duration.between(placedOn, now).toMillis() / trapTime().toMillis();
		return Math.max(0, Math.min(1, relative));
	}
}
