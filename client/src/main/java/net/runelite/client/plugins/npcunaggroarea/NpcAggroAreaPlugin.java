/*
 * Copyright (c) 2018, Woox <https://github.com/wooxsolo>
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
package net.runelite.client.plugins.npcunaggroarea;

import com.google.common.base.Splitter;
import com.google.common.base.Strings;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javax.inject.Inject;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.Notifier;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.WildcardMatcher;

/**
 * academy: RuneLite's NPC Aggression Timer for this world's rule (the server's Region.isTolerated, RegionManager.move):
 * an NPC stops attacking on sight once the player has been 10 minutes (wall clock, whatever the tick) in the 64x64
 * map region they stand in. Entering another region, or logging in, starts the 10 minutes again; the Wilderness never
 * tolerates, and an NPC under half the player's combat level isn't aggressive at all. So the safe area is the region's
 * square, known at once: OSRS's two remembered tiles and their calibration are gone, and so is the timer kept over a
 * logout (the world restarts it). Cut: the Slayer task option (no Slayer plugin service here).
 */
@PluginDescriptor(
	name = "NPC Aggression Timer",
	description = "Highlights the unaggressive area of NPCs nearby and timer until it becomes active",
	tags = {"highlight", "lines", "unaggro", "aggro", "aggressive", "npcs", "area", "slayer"},
	enabledByDefault = false
)
public class NpcAggroAreaPlugin extends Plugin
{
	static final Duration AGGRESSIVE_TIME_DURATION = Duration.ofMinutes(10);
	private static final Splitter NAME_SPLITTER = Splitter.on(',').omitEmptyStrings().trimResults();
	private static final int SKULL = 964; // RuneLite's demon head isn't in 530
	static final int REGION_SIZE = 64;

	@Inject
	private Client client;

	@Inject
	private NpcAggroAreaConfig config;

	@Inject
	private NpcAggroAreaOverlay overlay;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private Notifier notifier;

	/** The region the timer runs for (-1 none yet), and its south-west tile. */
	@Getter
	private int region = -1;

	@Getter
	private boolean active;

	@Getter
	private Instant endTime;

	private boolean notifyOnce;
	private List<String> npcNamePatterns;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
		npcNamePatterns = NAME_SPLITTER.splitToList(config.npcNamePatterns());
		region = -1;
		scanNpcs();
	}

	@Override
	protected void shutDown()
	{
		removeTimer();
		overlayManager.remove(overlay);
		region = -1;
		endTime = null;
		npcNamePatterns = null;
		active = false;
	}

	/** The region's south-west corner, in world tiles. */
	WorldPoint regionBase(int plane)
	{
		return new WorldPoint((region >> 8) * REGION_SIZE, (region & 0xFF) * REGION_SIZE, plane);
	}

	/** The world's region id of a tile, as RegionManager keys them (x >> 6 << 8 | y >> 6). */
	static int regionOf(WorldPoint p)
	{
		return (p.getX() >> 6) << 8 | (p.getY() >> 6);
	}

	/** The world's Wilderness (WildernessZone's borders): above ground, the Edgeville dungeon's part and regions 12192, 12193, 11937, 12961. */
	static boolean isInWilderness(WorldPoint p)
	{
		int x = p.getX(), y = p.getY();
		int region = regionOf(p);
		return x >= 2944 && x <= 3400 && y >= 3525 && y <= 3975
			|| x >= 3070 && x <= 3135 && y >= 9924 && y <= 10002
			|| region == 12192 || region == 12193 || region == 11937 || region == 12961;
	}

	private void removeTimer()
	{
		infoBoxManager.removeIf(t -> t instanceof AggressionTimer);
		endTime = null;
		notifyOnce = false;
	}

	private void resetTimer()
	{
		removeTimer();
		endTime = Instant.now().plus(AGGRESSIVE_TIME_DURATION);
		notifyOnce = true;
		infoBoxManager.addInfoBox(new AggressionTimer(AGGRESSIVE_TIME_DURATION, itemManager.getImage(SKULL, 1, false), this));
	}

	private boolean isNpcMatch(NPC npc)
	{
		NPCComposition composition = npc.getTransformedComposition();
		if (composition == null || Strings.isNullOrEmpty(composition.getName()))
		{
			return false;
		}

		// the world's AggressiveBehavior: a player over twice the NPC's combat level isn't a target
		int playerLvl = client.getLocalPlayer().getCombatLevel();
		int npcLvl = composition.getCombatLevel();
		if (npcLvl > 0 && playerLvl > npcLvl * 2 && !isInWilderness(npc.getWorldLocation()))
		{
			return false;
		}

		String npcName = composition.getName().toLowerCase();
		for (String pattern : npcNamePatterns)
		{
			if (WildcardMatcher.matches(pattern, npcName))
			{
				return true;
			}
		}
		return false;
	}

	private void scanNpcs()
	{
		active = config.alwaysActive();
		if (!active && client.getGameState() == GameState.LOGGED_IN)
		{
			for (NPC npc : client.getNpcs())
			{
				if (isNpcMatch(npc))
				{
					active = true;
					break;
				}
			}
		}
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		if (!active && isNpcMatch(event.getNpc()))
		{
			active = true;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (client.getLocalPlayer() == null)
		{
			return;
		}
		WorldPoint location = client.getLocalPlayer().getWorldLocation();

		if (active && notifyOnce && endTime != null && Instant.now().isAfter(endTime))
		{
			if (config.notifyExpire())
			{
				notifier.notify("NPC aggression has expired!");
			}
			notifyOnce = false;
		}

		int now = regionOf(location);
		if (now != region)
		{
			region = now;
			if (isInWilderness(location))
			{
				removeTimer(); // the Wilderness's NPCs never tire of you
			}
			else
			{
				resetTimer();
			}
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!NpcAggroAreaConfig.CONFIG_GROUP.equals(event.getGroup()))
		{
			return;
		}
		switch (event.getKey())
		{
			case "npcUnaggroNames":
				npcNamePatterns = NAME_SPLITTER.splitToList(config.npcNamePatterns());
				// fall through
			case "npcUnaggroAlwaysActive":
				scanNpcs();
				break;
		}
	}

	boolean shouldDisplayTimer()
	{
		return active && config.showTimer();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGGED_IN:
				scanNpcs();
				break;
			case LOGIN_SCREEN:
			case HOPPING:
				// the world starts the region's 10 minutes again at the next login
				region = -1;
				removeTimer();
				break;
		}
	}
}
