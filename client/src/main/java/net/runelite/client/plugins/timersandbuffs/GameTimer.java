/*
 * Copyright (c) 2017, Seth <Sethtroll3@gmail.com>
 * Copyright (c) 2017, Adam <Adam@sigterm.info>
 * Copyright (c) 2018, Jordan Atwood <jordan.atwood423@gmail.com>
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
package net.runelite.client.plugins.timersandbuffs;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalUnit;
import javax.annotation.Nullable;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.Skill;
import static net.runelite.client.util.RSTimeUnit.GAME_TICKS;

/**
 * academy: the timers this world has, with its ids and lengths (the server's source). A SPRITE timer's image is
 * its spell's button on the spellbook interface (192 modern, 193 ancient, 430 lunar; the child is the server's spell
 * id); a SKILL timer's is the skill's icon. Lengths the server counts in ticks are GAME_TICKS (this world's tick); the
 * ones it counts in real time (secondsToTicks, System.currentTimeMillis) are seconds or minutes.
 */
@Getter(AccessLevel.PACKAGE)
enum GameTimer
{
	ANTIFIRE(2452, GameTimerImageType.ITEM, "Antifire", 600, GAME_TICKS, true),
	OVERLOAD(14713, GameTimerImageType.ITEM, "Overload", 5, ChronoUnit.MINUTES, true), // the server's content.herblore.Overload: 5 minutes of real time
	CANNON(10, GameTimerImageType.ITEM, "Cannon", 2500, GAME_TICKS),
	MAGICIMBUE(spell(430, 13), GameTimerImageType.SPRITE, "Magic imbue", 20, GAME_TICKS),
	BIND(spell(192, 12), GameTimerImageType.SPRITE, "Bind", 181, 9, GAME_TICKS, true),
	SNARE(spell(192, 30), GameTimerImageType.SPRITE, "Snare", 180, 17, GAME_TICKS, true),
	ENTANGLE(spell(192, 56), GameTimerImageType.SPRITE, "Entangle", 179, 25, GAME_TICKS, true),
	ICERUSH(spell(193, 0), GameTimerImageType.SPRITE, "Ice rush", 361, 8, GAME_TICKS, true),
	ICEBURST(spell(193, 2), GameTimerImageType.SPRITE, "Ice burst", 363, 16, GAME_TICKS, true),
	ICEBLITZ(spell(193, 1), GameTimerImageType.SPRITE, "Ice blitz", 367, 24, GAME_TICKS, true),
	ICEBARRAGE(spell(193, 3), GameTimerImageType.SPRITE, "Ice barrage", 369, 32, GAME_TICKS, true),
	VENGEANCE(spell(430, 14), GameTimerImageType.SPRITE, "Vengeance", 50, GAME_TICKS),
	GOD_WARS_ALTAR(Skill.PRAYER.ordinal(), GameTimerImageType.SKILL, "God wars altar", 10, ChronoUnit.MINUTES),
	CHARGE(spell(192, 58), GameTimerImageType.SPRITE, "Charge", 700, GAME_TICKS),
	ANTIPOISON(2446, GameTimerImageType.ITEM, "Antipoison", true),
	TELEBLOCK(spell(192, 63), GameTimerImageType.SPRITE, "Teleblock", 500, GAME_TICKS, true),
	PICKPOCKET_STUN(Skill.THIEVING.ordinal(), GameTimerImageType.SKILL, "Stunned", true),
	;

	private final long time;
	@Nullable
	private final TemporalUnit unit; // null: the server says how long
	@Nullable
	private final Integer graphicId;
	private final String description;
	private final boolean removedOnDeath;
	private final int imageId;
	private final GameTimerImageType imageType;

	GameTimer(int imageId, GameTimerImageType idType, String description, Integer graphicId, long time, TemporalUnit unit, boolean removedOnDeath)
	{
		this.description = description;
		this.graphicId = graphicId;
		this.time = time;
		this.unit = unit;
		this.imageId = imageId;
		this.imageType = idType;
		this.removedOnDeath = removedOnDeath;
	}

	GameTimer(int imageId, GameTimerImageType idType, String description, long time, TemporalUnit unit, boolean removeOnDeath)
	{
		this(imageId, idType, description, null, time, unit, removeOnDeath);
	}

	GameTimer(int imageId, GameTimerImageType idType, String description, long time, TemporalUnit unit)
	{
		this(imageId, idType, description, null, time, unit, false);
	}

	GameTimer(int imageId, GameTimerImageType idType, String description, boolean removedOnDeath)
	{
		this.time = 0;
		this.unit = null;
		this.graphicId = null;
		this.description = description;
		this.removedOnDeath = removedOnDeath;
		this.imageId = imageId;
		this.imageType = idType;
	}

	/** academy: worked out as it is asked for, since a game tick is that of the world played. */
	@Nullable
	Duration getDuration()
	{
		return unit == null ? null : Duration.of(time, unit);
	}

	/** academy: a spellbook button's component id. */
	private static int spell(int spellbook, int spellId)
	{
		return spellbook << 16 | spellId;
	}
}
