/*
 * Copyright (c) 2018, Tomas Slusny <slusnucky@gmail.com>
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
package net.runelite.client.plugins.playerindicators;

import java.awt.Color;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Value;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;

/**
 * academy: RuneLite's groups as 530 has them: the local player, friends, the clan chat (OSRS's friends chat), team
 * members (the same team, from a team cape or a Castle Wars or Stealing Creation side: Player.getTeam) and everyone
 * else, first match wins. The world's bots are players like any other here. PvP means the Wilderness.
 */
@Singleton
class PlayerIndicatorsService
{
	private final Client client;
	private final PlayerIndicatorsConfig config;

	@Inject
	private PlayerIndicatorsService(Client client, PlayerIndicatorsConfig config)
	{
		this.config = config;
		this.client = client;
	}

	void forEachPlayer(final BiConsumer<Player, Decorations> consumer)
	{
		for (Player player : client.getPlayers())
		{
			Decorations decorations = getDecorations(player);
			if (decorations != null && decorations.getColor() != null)
			{
				consumer.accept(player, decorations);
			}
		}
	}

	Decorations getDecorations(Player player)
	{
		if (player.getName() == null)
		{
			return null;
		}

		final Predicate<PlayerIndicatorsConfig.HighlightSetting> isEnabled = (hs) -> hs == PlayerIndicatorsConfig.HighlightSetting.ENABLED ||
			(hs == PlayerIndicatorsConfig.HighlightSetting.PVP && inWilderness());

		Color color = null;
		Player local = client.getLocalPlayer();
		if (player == local)
		{
			if (isEnabled.test(config.highlightOwnPlayer()))
			{
				color = config.getOwnPlayerColor();
			}
		}
		else if (player.isFriend() && isEnabled.test(config.highlightFriends()))
		{
			color = config.getFriendColor();
		}
		else if (player.isClanMember() && isEnabled.test(config.highlightFriendsChat()))
		{
			color = config.getFriendsChatMemberColor();
		}
		else if (player.getTeam() > 0 && local != null && local.getTeam() == player.getTeam() && isEnabled.test(config.highlightTeamMembers()))
		{
			color = config.getTeamMemberColor();
		}
		else if (!player.isClanMember() && isEnabled.test(config.highlightOthers()))
		{
			color = config.getOthersColor();
		}

		if (color == null)
		{
			return null;
		}

		return new Decorations(color);
	}

	/** In the Wilderness, above ground or in its dungeons (530 has no PvP area varbit). */
	private boolean inWilderness()
	{
		Player local = client.getLocalPlayer();
		WorldPoint p = local == null ? null : local.getWorldLocation();
		return p != null && p.getX() >= 2944 && p.getX() < 3392 && (p.getY() >= 3520 && p.getY() < 3968 || p.getY() >= 9920 && p.getY() < 10368);
	}

	@Value
	static class Decorations
	{
		Color color;
	}
}
