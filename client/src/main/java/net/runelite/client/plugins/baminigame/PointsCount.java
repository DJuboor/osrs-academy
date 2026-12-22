/*
 * Copyright (c) 2022, BegOsrs <https://github.com/begosrs>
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

/** academy: the role points a Round and a Session count alike: whose, by the Points tracking setting. */
class PointsCount
{
	private final int[] rolePoints = new int[Role.values().length];

	void addWave(Wave wave, RolePointsTrackingMode trackingMode)
	{
		final int player = trackingMode.ordinal() - RolePointsTrackingMode.PLAYER_ONE.ordinal();
		final boolean isPlayerTracking = player >= 0 && player < wave.getPlayerRoles().length;
		// whose role counts: mine, or the tracked player's
		final Role tracked = trackingMode == RolePointsTrackingMode.MINE ? wave.getRole()
			: isPlayerTracking ? wave.getPlayerRoles()[player] : null;
		for (Role role : Role.values())
		{
			if (trackingMode == RolePointsTrackingMode.ALL || role == tracked || trackingMode.name().equals(role.name()))
			{
				rolePoints[role.ordinal()] += wave.getRolesPoints()[role.ordinal()];
			}
			else if (tracked != null && wave.getNumber() == Round.ENDING_WAVE)
			{
				rolePoints[role.ordinal()] += 5; // the queen's points in each other role
			}
		}
	}

	int[] getRolesPoints()
	{
		return rolePoints;
	}

	int getRolePoints(Role role)
	{
		return rolePoints[role.ordinal()];
	}

	void resetRolePoints()
	{
		java.util.Arrays.fill(rolePoints, 0);
	}
}
