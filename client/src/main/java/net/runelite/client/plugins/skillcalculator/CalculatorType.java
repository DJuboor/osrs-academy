/*
 * Copyright (c) 2018, Kruithne <kruithne@gmail.com>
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
package net.runelite.client.plugins.skillcalculator;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.Getter;
import net.runelite.api.Skill;

/**
 * academy: RuneLite's calculators, one per skill this world's actions are listed for. RuneLite keeps each skill's
 * actions and bonuses in enums of OSRS's items; here they are this world's, read from skill_&lt;skill&gt;.json
 * (made from the world's own tables by client/tools/skill_calculator_data.py, now in git history), Summoning among them.
 */
enum CalculatorType
{
	MINING(Skill.MINING),
	AGILITY(Skill.AGILITY),
	SMITHING(Skill.SMITHING),
	HERBLORE(Skill.HERBLORE),
	FISHING(Skill.FISHING),
	THIEVING(Skill.THIEVING),
	COOKING(Skill.COOKING),
	PRAYER(Skill.PRAYER),
	CRAFTING(Skill.CRAFTING),
	FIREMAKING(Skill.FIREMAKING),
	MAGIC(Skill.MAGIC),
	FLETCHING(Skill.FLETCHING),
	WOODCUTTING(Skill.WOODCUTTING),
	RUNECRAFT(Skill.RUNECRAFT),
	FARMING(Skill.FARMING),
	CONSTRUCTION(Skill.CONSTRUCTION),
	HUNTER(Skill.HUNTER),
	SUMMONING(Skill.SUMMONING);

	@Getter
	private final Skill skill;
	private Data data;

	CalculatorType(Skill skill)
	{
		this.skill = skill;
	}

	List<SkillBonus> getSkillBonuses()
	{
		return data().bonuses;
	}

	List<SkillAction> getSkillActions()
	{
		return data().actions;
	}

	private Data data()
	{
		if (data == null)
		{
			String file = "skill_" + skill.getName().toLowerCase() + ".json";
			try (Reader in = new InputStreamReader(CalculatorType.class.getResourceAsStream(file), StandardCharsets.UTF_8))
			{
				data = new Gson().fromJson(in, Data.class);
			}
			catch (java.io.IOException e)
			{
				throw new UncheckedIOException(e);
			}
		}
		return data;
	}

	private static final class Data
	{
		List<SkillBonus> bonuses;
		List<SkillAction> actions;
	}

	/** An action: what it makes or does, the level it needs, its XP before the world's rate, and its item's icon. */
	@Getter
	static final class SkillAction
	{
		private String name;
		private int level;
		private float xp;
		private int icon;
	}

	/**
	 * A bonus the server adds to an action's XP, as a multiplier. Bonuses stack, except two of the same group (the
	 * brawling gloves in and out of the Wilderness, the altars), as RuneLite's getCanBeStackedWith.
	 */
	@Getter
	static final class SkillBonus
	{
		private String name;
		private float value;
		private String group;

		boolean canBeStackedWith(SkillBonus other)
		{
			return other != this && (group == null || !group.equals(other.group));
		}
	}
}
