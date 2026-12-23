/*
 * Copyright (c) 2017, Adam <Adam@sigterm.info>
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

/**
 * academy: this world's Barbarian Assault: 530's items and objects, and the varps the server's BATrackerVarps sends in
 * place of OSRS's varbits (the same layout, held to it by BaMinigameTest and the server's BarbarianAssaultTest).
 */
final class BaIds
{
	static final int CRACKERS = 10513, TOFU = 10514, WORMS = 10515;
	static final int GREEN_EGG = 10531, RED_EGG = 10532, BLUE_EGG = 10533, YELLOW_EGG = 10534;
	static final int POISON_TOFU = 10539, POISON_WORMS = 10540, POISON_MEAT = 10541;
	static final int FULL_VIAL = 10542;
	static final int LOGS = 1511, HAMMER = 2347;
	static final int BRONZE_ARROW = 882, IRON_ARROW = 884, STEEL_ARROW = 886, MITHRIL_ARROW = 888;

	static final int BROKEN_TRAP = 20231;
	static final int HOPPER_FIRST = 20264, HOPPER_LAST = 20266;

	/** The post-wave screen, and in it the wave's counts: runners past, hitpoints healed, wrong poison, eggs, wrong attacks. */
	static final int REWARD = 497;
	static final int RUNNERS_PASSED = 15, HP_HEALED = 20, WRONG_POISON = 21, EGGS = 22, WRONG_ATTACKS = 23;
	/** The lobby's team overlay: its rows "Name (Role)". */
	static final int TEAM = 256, TEAM_ROW = 6;

	static final int STATE = 3580, SCORE = 3581, POINTS = 3582, GAINED = 3584, BREAKDOWN = 3585;
	/** The team in the wave, two to a varp. */
	static final int TEAM_ROLES = 3586, TEAM_ROLES_VARPS = 3;

	private BaIds()
	{
	}

	private static int bits(int value, int at, int size)
	{
		return value >>> at & (1 << size) - 1;
	}

	/** The wave the player is in, 0 for none. */
	static int wave(int state)
	{
		return bits(state, 0, 4);
	}

	static Role role(int state)
	{
		return Role.values()[bits(state, 4, 2)];
	}

	/** The role a varp of the team gives the player with an index, null if it doesn't hold them. */
	static Role teamRole(int team, int playerId)
	{
		for (int at = 0; at <= 13; at += 13)
		{
			if (playerId > 0 && bits(team, at, 11) == playerId)
			{
				return Role.values()[bits(team, at + 11, 2)];
			}
		}
		return null;
	}

	/** Eggs in the launchers: red, green, blue, omega. */
	static int launcherEggs(int state, int egg)
	{
		return bits(state, 6 + 3 * egg, 3);
	}

	/** Whether all of a kind are dead: fighters, rangers, healers, runners. */
	static boolean allDead(int state, int kind)
	{
		return bits(state, 18 + kind, 1) == 1;
	}

	/** Eggs collected less eggs exploded. */
	static int eggs(int score)
	{
		return bits(score, 0, 7) - bits(score, 7, 7);
	}

	static int hpHealed(int score)
	{
		return bits(score, 14, 14);
	}

	/** A role's honour points, from the two varps. */
	static int points(int first, int second, Role role)
	{
		return bits(role.ordinal() < 2 ? first : second, role.ordinal() % 2 * 13, 13);
	}

	/** What the wave just won gave a role. */
	static int gained(int gained, Role role)
	{
		return bits(gained, role.ordinal() * 7, 7);
	}

	/** Its points for or lost to wrong attacks, runners past, eggs, healing and wrong poison (the lost ones below 0). */
	static int breakdown(int breakdown, int row)
	{
		int points = bits(breakdown, row * 5, 5);
		return row == 2 || row == 3 ? points : -points;
	}
}
