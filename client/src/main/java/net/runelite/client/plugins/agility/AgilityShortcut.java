/*
 * Copyright (c) 2018, SomeoneWithAnInternetConnection
 * Copyright (c) 2019, MrGroggle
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
package net.runelite.client.plugins.agility;

import lombok.Getter;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;

/**
 * academy: RuneLite's AgilityShortcut (net.runelite.client.game) with this world's shortcuts: the loc ids and the
 * Agility level each handler in the server checks (server/src/main/content/..., cited per entry). Kept in the plugin as
 * nothing else here uses it. RuneLite's world map fields are cut (no world map). Arandar's rocks (9296/9297) are left
 * out: their level depends on where the player stands, not on the loc.
 */
@Getter
enum AgilityShortcut
{
	// global/skill/agility/shortcuts/AlKharidPitShortcut.java
	AL_KHARID_MINE_PIT(38, 9331, 9332),
	// global/skill/agility/shortcuts/BarSqueezeShortcut.java
	BAR_SQUEEZE(1, 2186),
	BAR_SQUEEZE_66(66, 9334, 9337),
	// global/skill/agility/shortcuts/BasaltRockShortcut.kt (Waterbirth)
	BASALT_ROCKS(1, 4550, 4551, 4552, 4553, 4554, 4555, 4556, 4557, 4558, 4559),
	// global/skill/agility/shortcuts/CrumblingWallShortcut.java (Falador)
	FALADOR_CRUMBLING_WALL(5, 11844),
	// global/skill/agility/shortcuts/FenceJumpShortcut.java (Lumbridge)
	LUMBRIDGE_FENCE(13, 9300),
	// global/skill/agility/shortcuts/LogBalanceShortcut.java
	COAL_TRUCKS_LOG(20, 2296),
	FREMENNIK_LOG(48, 9322, 9324),
	ARDOUGNE_LOG(33, 35997, 35999),
	KARAMJA_LOG(1, 2332),
	ISAFDAR_LOGS(45, 3931, 3932, 3933),
	// global/skill/agility/shortcuts/MonkeyBarShortcut.java
	EDGEVILLE_MONKEYBARS(1, 29375),
	YANILLE_MONKEYBARS(57, 2321),
	// global/skill/agility/shortcuts/PipeShortcut.kt
	YANILLE_PIPE(49, 2290),
	BRIMHAVEN_PIPE_22(22, 5099),
	BRIMHAVEN_PIPE_34(34, 5100),
	TAVERLEY_PIPE(70, 9293),
	BARBARIAN_PIPE(35, 20210),
	EDGEVILLE_PIPE(51, 29370),
	// global/skill/agility/shortcuts/RockClimbShortcut.kt
	ROCK_CLIMB(1, 9335, 9336, 2231),
	EAGLES_PEAK_ROCKS(25, 19849),
	GOD_WARS_ROCKS(60, 26323, 26324, 26327, 26328),
	// global/skill/agility/shortcuts/SteppingStoneShortcut.kt
	KARAMJA_STEPPING_STONES(30, 2333, 2335),
	STEPPING_STONE_31(31, 9315),
	// global/skill/agility/shortcuts/StrangeFloorShortcut.java (Taverley Dungeon)
	TAVERLEY_STRANGE_FLOOR(80, 9294),
	// global/skill/agility/shortcuts/TunnelShortcut.java
	TUNNEL_26(26, 9309, 9310),
	TUNNEL_16(16, 9301, 9302),
	TUNNEL(1, 14922),
	// global/skill/agility/shortcuts/ZanarisSqueezeShortcut.java: 66 at two of its locs, 46 elsewhere
	ZANARIS_SQUEEZE_66(66, 12127)
		{
			@Override
			boolean matches(TileObject object)
			{
				return isZanaris66(object);
			}
		},
	ZANARIS_SQUEEZE(46, 12127)
		{
			@Override
			boolean matches(TileObject object)
			{
				return !isZanaris66(object);
			}
		},
	// global/skill/agility/shortcuts/grapple/*.kt (crossbow grapples; their Ranged/Strength levels aren't checked here)
	AL_KHARID_GRAPPLE(8, 17068),
	FALADOR_GRAPPLE(11, 17049, 17050),
	YANILLE_GRAPPLE(11, 17047),
	CATHERBY_GRAPPLE(32, 17042),
	WATER_ORB_GRAPPLE(36, 17062),
	KARAMJA_GRAPPLE(53, 17074),
	// region/misthalin/varrock/handlers/GrandExchangeShortcut.kt
	GRAND_EXCHANGE_TUNNEL(21, 9311, 9312),
	// region/desert/sophanem/handlers/WallShortcut.java
	SOPHANEM_WALL(21, 6620),
	// region/misthalin/draynor/handlers/DraynorManorShortcutListener.kt
	DRAYNOR_MANOR_RAILING(28, 37703),
	// region/karamja/handlers/MossGiantRopePlugin.java
	MOSS_GIANT_ROPE(10, 2322, 2323);

	private static final WorldPoint ZANARIS_66_A = new WorldPoint(2408, 4395, 0);
	private static final WorldPoint ZANARIS_66_B = new WorldPoint(2415, 4402, 0);

	private final int level;
	private final int[] obstacleIds;

	AgilityShortcut(int level, int... obstacleIds)
	{
		this.level = level;
		this.obstacleIds = obstacleIds;
	}

	boolean matches(TileObject object)
	{
		return true;
	}

	private static boolean isZanaris66(TileObject object)
	{
		WorldPoint wp = object.getWorldLocation();
		return ZANARIS_66_A.equals(wp) || ZANARIS_66_B.equals(wp);
	}
}
