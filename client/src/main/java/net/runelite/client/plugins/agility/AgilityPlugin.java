/*
 * Copyright (c) 2018, Adam <Adam@sigterm.info>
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

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import net.runelite.api.Player;
import static net.runelite.api.Skill.AGILITY;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.StatChanged;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: RuneLite's Agility plugin for this world's courses and shortcuts. RuneLite keeps its obstacles from the
 * object spawn events; here each game tick looks the scene's locs up (as Object Markers does). A lap counts when
 * Agility xp comes in and, by the end of that tick, the player stands on the course's end tile: the world sends the
 * last obstacle's xp and the lap bonus as two stat packets, and sometimes before the move that ends the lap (the
 * pyramid's doorway), so the check waits for the tick's player update. Cut: marks of grace, the Brimhaven arena
 * ticket timer and its notification, Prifddinas portals, traps, Hallowed Sepulchre and Colossal Wyrm.
 */
@PluginDescriptor(
	name = "Agility",
	description = "Show helpful information about agility courses and obstacles",
	tags = {"overlay", "shortcuts", "skilling"}
)
@Slf4j
public class AgilityPlugin extends Plugin
{
	// the stick the Werewolf course's Agility Boss throws: Items.STICK_4179 in
	// region/morytania/werewolfagility/AgilityCourse.kt
	private static final int STICK = 4179;

	@Getter
	private volatile Map<TileObject, Obstacle> obstacles = Collections.emptyMap();

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private AgilityOverlay agilityOverlay;

	@Inject
	private LapCounterOverlay lapCounterOverlay;

	@Inject
	private Client client;

	@Inject
	private AgilityConfig config;

	@Getter
	@Setter(AccessLevel.PACKAGE)
	private AgilitySession session;

	private int lastAgilityXp = -1;
	private boolean agilityXpGained;

	@Getter
	private int agilityLevel;

	@Getter(AccessLevel.PACKAGE)
	private WorldPoint stickTile;

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(agilityOverlay);
		overlayManager.add(lapCounterOverlay);
		agilityLevel = client.getBoostedSkillLevel(AGILITY);
	}

	@Override
	protected void shutDown() throws Exception
	{
		overlayManager.remove(agilityOverlay);
		overlayManager.remove(lapCounterOverlay);
		obstacles = Collections.emptyMap();
		session = null;
		agilityLevel = 0;
		lastAgilityXp = -1;
		agilityXpGained = false;
		stickTile = null;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case HOPPING:
			case LOGIN_SCREEN:
				session = null;
				lastAgilityXp = -1;
				break;
			case LOADING:
				obstacles = Collections.emptyMap();
				stickTile = null;
				break;
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged statChanged)
	{
		if (statChanged.getSkill() != AGILITY)
		{
			return;
		}

		agilityLevel = statChanged.getBoostedLevel();

		// Store previous agility level for possible goal laps recalculation
		final int previousLevel = Experience.getLevelForXp(Math.max(lastAgilityXp, 0));
		// Determine how much EXP was actually gained (none for the first packet after login)
		int agilityXp = statChanged.getXp();
		int skillGained = lastAgilityXp < 0 ? 0 : agilityXp - lastAgilityXp;
		lastAgilityXp = agilityXp;

		if (skillGained > 0)
		{
			agilityXpGained = true;
		}

		if (session != null && previousLevel != statChanged.getLevel())
		{
			session.recalculateLapsTillGoal(client);
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		refreshObstacles();

		if (agilityXpGained)
		{
			agilityXpGained = false;
			checkLap();
		}
	}

	/** RuneLite's StatChanged course check, once the tick's player update has moved the player. */
	private void checkLap()
	{
		Player local = client.getLocalPlayer();
		if (local == null || !config.showLapCount())
		{
			return;
		}

		WorldPoint location = local.getWorldLocation();
		log.debug("Gained xp at {}", location);

		Courses course = Courses.getCourse(location.getRegionID());
		if (course == null || Arrays.stream(course.getCourseEndWorldPoints()).noneMatch(wp -> wp.equals(location)))
		{
			return;
		}

		trackSession(course);
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned itemSpawned)
	{
		if (obstacles.isEmpty())
		{
			return;
		}

		if (itemSpawned.getItem().getId() == STICK)
		{
			stickTile = itemSpawned.getTile().getWorldLocation();
		}
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned itemDespawned)
	{
		if (itemDespawned.getItem().getId() == STICK && itemDespawned.getTile().getWorldLocation().equals(stickTile))
		{
			stickTile = null;
		}
	}

	private void trackSession(Courses course)
	{
		if (session == null || session.getCourse() != course)
		{
			session = new AgilitySession(course);
			log.debug("Started new agility session for course: {}", course);
		}

		session.incrementLapCount(client);
	}

	/** RuneLite's onTileObject, for every loc of the scene's plane. */
	private void refreshObstacles()
	{
		Map<TileObject, Obstacle> found = new HashMap<>();
		for (TileObject newObject : client.getTileObjects())
		{
			if (Obstacles.OBSTACLE_IDS.contains(newObject.getId()))
			{
				found.put(newObject, new Obstacle(null));
			}

			if (Obstacles.SHORTCUT_OBSTACLE_IDS.containsKey(newObject.getId()))
			{
				AgilityShortcut closestShortcut = null;

				// academy: the first shortcut of this id whose locs match (none of this world's have a location)
				for (AgilityShortcut shortcut : Obstacles.SHORTCUT_OBSTACLE_IDS.get(newObject.getId()))
				{
					if (shortcut.matches(newObject))
					{
						closestShortcut = shortcut;
						break;
					}
				}

				if (closestShortcut != null)
				{
					found.put(newObject, new Obstacle(closestShortcut));
				}
			}
		}
		obstacles = found;
	}
}
