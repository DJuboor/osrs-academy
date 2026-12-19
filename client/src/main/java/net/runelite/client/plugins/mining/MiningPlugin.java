/*
 * Copyright (c) 2019, Adam <Adam@sigterm.info>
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
package net.runelite.client.plugins.mining;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.client.util.InventoryGain;
import net.runelite.api.Constants;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: RuneLite's Mining for this world (the server's MiningListener and MiningNode). The session starts on the
 * world's "You swing your pickaxe at the rock." and counts its "You manage to mine some ..." and gem rock lines
 * (RuneLite reads the XP tracker's actions, a service this client doesn't bind); rune essence has no line, so it isn't
 * counted. 530 has no script that gives a mined rock's timer, so a rock's timer starts when the client sees its loc
 * turn into its empty rock, runs the world's respawn time for those online over its respawn dial (varps 3459, 3457), and ends when
 * the rock is seen back on its tile. Cut: Motherlode, gold and calcified veins,
 * amethyst, barronite and Daeyalt (none of them in 530), Arceuus dense essence and the wall animations.
 */
@PluginDescriptor(
	name = "Mining",
	description = "Show mining statistics and ore respawn timers",
	tags = {"overlay", "skilling", "timers"},
	enabledByDefault = false
)
@Slf4j
public class MiningPlugin extends Plugin
{
	private static final Pattern MINING_PATTERN = Pattern.compile("You swing your pickaxe at the rock\\.");

	// academy: a rock's ore (or a gem rock's gem) in the inventory
	private static final Pattern MINED_PATTERN = Pattern.compile("You manage to mine some [\\w ]+\\.|You just mined an? [\\w ]+!");

	@Inject
	private Client client;

	private final InventoryGain mined = new InventoryGain();

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private MiningOverlay overlay;

	@Inject
	private MiningRocksOverlay rocksOverlay;

	@Inject
	private MiningConfig config;

	@Getter
	@Nullable
	@Setter(AccessLevel.PACKAGE)
	private MiningSession session;

	/** academy: the server's respawn dial in hundredths (RespawnDial), 0 from a world that doesn't send it. */
	static final int RESPAWN_DIAL_VARP = 3457;

	/** academy: how many the server counts online for a respawn, its bots too (RespawnDial), 0 from a world that doesn't send it. */
	static final int ONLINE_VARP = 3459;

	@Getter(AccessLevel.PACKAGE)
	private final List<RockRespawn> respawns = new ArrayList<>();

	@Getter
	private boolean isMining;

	/** academy: the rock or empty rock last seen on each tile, to see a rock mined out. */
	private final Map<WorldPoint, Integer> rocks = new HashMap<>();

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
		overlayManager.add(rocksOverlay);
	}

	@Override
	protected void shutDown() throws Exception
	{
		session = null;
		isMining = false;
		overlayManager.remove(overlay);
		overlayManager.remove(rocksOverlay);
		respawns.clear();
		rocks.clear();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.HOPPING || event.getGameState() == GameState.LOGIN_SCREEN)
		{
			respawns.clear();
		}
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			rocks.clear();
		}
	}

	@Subscribe
	public void onAnimationChanged(final AnimationChanged event)
	{
		Player local = client.getLocalPlayer();

		if (event.getActor() != local)
		{
			return;
		}

		isMining |= MiningAnimation.MINING_ANIMATIONS.contains(local.getAnimation());
	}

	@Subscribe
	public void onGameTick(GameTick gameTick)
	{
		for (int n = mined.tick(client); n > 0 && session != null; n--)
		{
			session.incrementMined();
		}
		respawns.removeIf(RockRespawn::isExpired);
		checkRocks();

		Player local = client.getLocalPlayer();
		if (session == null || session.getLastMined() == null || local == null)
		{
			return;
		}

		if (isMining && MiningAnimation.MINING_ANIMATIONS.contains(local.getAnimation()))
		{
			session.setLastMined();
			return;
		}

		Duration statTimeout = Duration.ofMinutes(config.statTimeout());
		Duration sinceMined = Duration.between(session.getLastMined(), Instant.now());

		if (sinceMined.compareTo(statTimeout) >= 0)
		{
			resetSession();
		}
	}

	public void resetSession()
	{
		session = null;
		isMining = false;
	}

	/**
	 * academy: RuneLite starts a timer from the mined rock's overlay timer script; 530 has none, so a tile whose rock
	 * has become its empty rock since the last tick starts one here.
	 */
	private void checkRocks()
	{
		int plane = client.getPlane();
		int dial = client.getVarpValue(RESPAWN_DIAL_VARP);
		int online = client.getVarpValue(ONLINE_VARP);
		for (int x = 0; x < Constants.SCENE_SIZE; x++)
		{
			for (int y = 0; y < Constants.SCENE_SIZE; y++)
			{
				for (TileObject object : client.getTileObjects(x, y))
				{
					int id = object.getId();
					if (!Rock.isRockOrEmpty(id))
					{
						continue;
					}

					rockSeen(WorldPoint.fromScene(client, x, y, plane), id, dial, online);
				}
			}
		}
	}

	/**
	 * academy: a rock or empty rock seen on a tile this tick. A rock that has become its empty rock starts a timer of
	 * its respawn time with [online] on the world over the respawn dial (in hundredths, 0 for none); a rock with ore on a tile ends
	 * the tile's timer at once, whatever the estimate said.
	 */
	void rockSeen(WorldPoint point, int id, int dial, int online)
	{
		Integer before = rocks.put(point, id);
		if (Rock.isRock(id))
		{
			respawns.removeIf(r -> r.getWorldPoint().equals(point));
			return;
		}

		int ticks = before == null ? -1 : Rock.respawnTicks(before, id, online);
		if (ticks > 0)
		{
			addRockRespawn(Rock.ROCK, point, dial > 0 ? Math.max(1, Math.round(ticks * 100f / dial)) : ticks);
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() == ChatMessageType.GAMEMESSAGE)
		{
			if (MINING_PATTERN.matcher(event.getMessage()).matches())
			{
				if (session == null)
				{
					session = new MiningSession();
				}

				session.setLastMined();
			}
			else if (MINED_PATTERN.matcher(event.getMessage()).matches() && session != null)
			{
				session.setLastMined();
				mined.message(); // counted at the tick: a batch's ore (InventoryGain)
			}
		}
	}

	private void addRockRespawn(Rock rock, WorldPoint point, int ticks)
	{
		RockRespawn rockRespawn = new RockRespawn(rock, point, Instant.now(), ticks * Constants.GAME_TICK_LENGTH, rock.getZOffset());
		respawns.add(rockRespawn);
		log.debug("Adding respawn for rock: {} coord: {} ticks: {}", rock, point, ticks);
	}
}
