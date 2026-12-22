/*
 * Copyright (c) 2018, Cameron <https://github.com/noremac201>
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

import java.awt.Color;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.client.util.ColorUtil;

/** One wave: who played what, and once it is won what it gave. */
@Getter(AccessLevel.PACKAGE)
@RequiredArgsConstructor
class Wave
{
	/** Wrong attacks, runners past, eggs, healing, wrong poison. */
	private static final String[] SUMMARY_DESCRIPTIONS = {
		"Wrong att.",
		"Runners passed",
		"Eggs",
		"Heal",
		"Wrong pois.",
	};

	private final int number;
	private final Role role;
	private final Role[] playerRoles;
	private final int[] rolesPoints = new int[4];
	private final int[] amounts = new int[5];
	private final int[] points = new int[5];

	int getCollectedEggsCount()
	{
		return Math.max(0, amounts[2]);
	}

	int getHpHealed()
	{
		return Math.max(0, amounts[3]);
	}

	/** "Attacker: 23 / Defender: 17 ...", the numbers in the roles' colours. */
	static String pointsMessage(int[] rolesPoints, boolean colorful)
	{
		StringBuilder message = new StringBuilder();
		for (Role role : Role.values())
		{
			String points = String.valueOf(Math.max(0, rolesPoints[role.ordinal()]));
			message.append(message.length() == 0 ? "" : " / ").append(role.getName()).append(": ")
				.append(colorful ? ColorUtil.wrapWithColorTag(points, role.getColor()) : points);
		}
		return message.toString();
	}

	/** "Wrong att.: 3 (-2) / Runners passed: 0 ...". */
	static String summaryMessage(int[] amounts, int[] points, boolean colorful)
	{
		StringBuilder message = new StringBuilder();
		for (int i = 0; i < SUMMARY_DESCRIPTIONS.length; i++)
		{
			message.append(i == 0 ? "" : " / ").append(SUMMARY_DESCRIPTIONS[i]).append(": ").append(amounts[i]);
			if (points[i] != 0)
			{
				String count = (points[i] > 0 ? "+" : "") + points[i];
				Color color = points[i] < 0 ? BaMinigamePlugin.RED : BaMinigamePlugin.DARK_GREEN;
				message.append(" (").append(colorful ? ColorUtil.wrapWithColorTag(count, color) : count).append(")");
			}
		}
		return message.toString();
	}
}
