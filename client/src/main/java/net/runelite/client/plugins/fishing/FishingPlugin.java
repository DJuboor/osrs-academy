/*
 * Copyright (c) 2017, Seth <Sethtroll3@gmail.com>
 * Copyright (c) 2018, Levi <me@levischuck.com>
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
package net.runelite.client.plugins.fishing;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.client.util.InventoryGain;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.InteractingChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: RuneLite's Fishing for this world. The spots, tools and catch messages are the server's; the stats count
 * the catch messages (no XP tracker service to read); the tools are looked for each tick (no ItemContainerChanged).
 * RuneLite's minnow pie is a move timer for this world's spots, which move every 200 to 390 ticks (FishingNPC).
 * Cut: minnows, flying fish, aerial fishing and Tempoross (OSRS only), the Fishing Trawler timer and contribution
 * (this world's trawler sends no contribution, and rewriting its widget's text needs a component text API the client
 * does not have), and the overlay's Reset menu entry (overlay menu entries are not wired up in this client).
 */
@PluginDescriptor(
	name = "Fishing",
	description = "Show fishing stats and mark fishing spots",
	tags = {"overlay", "skilling"}
)
@Singleton
@Slf4j
public class FishingPlugin extends Plugin
{
	// the server's FishingListener ("You catch some shrimps.", "You catch a lobster.", "You catch an enormous shark!"),
	// BarbFishingPulse ("You catch a leaping trout.") and the Fishing cape's extra fish
	static final Pattern FISHING_CATCH_REGEX = Pattern.compile(
		"You catch (?:a|an|some) |Your expert aim catches you a second fish");

	// the server's FishingNPC: a spot that moved tries again 200 to 390 ticks later
	static final Duration SPOT_MOVE_MIN = Duration.ofMillis(200L * net.runelite.api.Constants.GAME_TICK_LENGTH);
	static final Duration SPOT_MOVE_MAX = Duration.ofMillis(390L * net.runelite.api.Constants.GAME_TICK_LENGTH);

	private static final int INVENTORY = 93;
	private static final int EQUIPMENT = 94;

	@Getter(AccessLevel.PACKAGE)
	private final FishingSession session = new FishingSession();

	@Getter(AccessLevel.PACKAGE)
	private final Map<Integer, MovedSpot> movedSpots = new HashMap<>();

	// where each spot (by NPC index) was last seen and on which tick, to tell a move from walking back into view
	private final Map<Integer, WorldPoint> seenLocations = new HashMap<>();
	private final Map<Integer, Integer> seenTicks = new HashMap<>();

	@Getter(AccessLevel.PACKAGE)
	private final List<NPC> fishingSpots = new ArrayList<>();

	@Getter(AccessLevel.PACKAGE)
	private FishingSpot currentSpot;

	@Inject
	private Client client;

	private final InventoryGain caught = new InventoryGain();

	@Inject
	private ClientThread clientThread;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private FishingConfig config;

	@Inject
	private FishingOverlay overlay;

	@Inject
	private FishingSpotOverlay spotOverlay;

	@Inject
	private FishingSpotMinimapOverlay fishingSpotMinimapOverlay;

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(overlay);
		overlayManager.add(spotOverlay);
		overlayManager.add(fishingSpotMinimapOverlay);
		// academy: the spots already in the scene when the plugin is turned on
		clientThread.invoke(() ->
		{
			for (NPC npc : client.getNpcs())
			{
				if (FishingSpot.findSpot(npc.getId()) != null && !fishingSpots.contains(npc))
				{
					fishingSpots.add(npc);
				}
			}
		});
	}

	@Override
	protected void shutDown() throws Exception
	{
		spotOverlay.setHidden(true);
		fishingSpotMinimapOverlay.setHidden(true);
		overlayManager.remove(overlay);
		overlayManager.remove(spotOverlay);
		overlayManager.remove(fishingSpotMinimapOverlay);
		clientThread.invoke(() ->
		{
			fishingSpots.clear();
			movedSpots.clear();
			seenLocations.clear();
			seenTicks.clear();
			currentSpot = null;
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged gameStateChanged)
	{
		GameState gameState = gameStateChanged.getGameState();
		if (gameState == GameState.CONNECTION_LOST || gameState == GameState.LOGIN_SCREEN || gameState == GameState.HOPPING)
		{
			fishingSpots.clear();
			movedSpots.clear();
		}
		if (gameState != GameState.LOGGED_IN)
		{
			// academy: after a region load an index can be another spot's
			seenLocations.clear();
			seenTicks.clear();
		}
	}

	void reset()
	{
		session.reset();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		// academy: this world's game messages are type 0 (OSRS's catches are SPAM)
		if (event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}

		var message = event.getMessage();
		if (FISHING_CATCH_REGEX.matcher(message).find())
		{
			caught.message(); // counted at the tick: a batch's fish (InventoryGain)
			spotOverlay.setHidden(false);
			fishingSpotMinimapOverlay.setHidden(false);
		}
	}

	@Subscribe
	public void onInteractingChanged(InteractingChanged event)
	{
		if (event.getSource() != client.getLocalPlayer())
		{
			return;
		}

		final Actor target = event.getTarget();

		if (!(target instanceof NPC))
		{
			return;
		}

		final NPC npc = (NPC) target;
		FishingSpot spot = FishingSpot.findSpot(npc.getId());

		if (spot == null)
		{
			return;
		}

		currentSpot = spot;
	}

	private boolean canPlayerFish(final ItemContainer itemContainer)
	{
		if (itemContainer == null)
		{
			return false;
		}

		for (Item item : itemContainer.getItems())
		{
			// the server's FishingOption tools and the barbarian rod
			switch (item.getId())
			{
				case 311: // harpoon
				case 10129: // barb-tail harpoon
				case 305: // big fishing net
				case 303: // small fishing net
				case 307: // fishing rod
				case 309: // fly fishing rod
				case 1585: // oily fishing rod
				case 11323: // barbarian rod
				case 301: // lobster pot
				case 13431: // crayfish cage
				case 3157: // karambwan vessel
					return true;
			}
		}

		return false;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		for (int n = caught.tick(client); n > 0; n--)
		{
			session.incrementFishCaught(Instant.now());
		}
		// academy: RuneLite's onItemContainerChanged, looked at each tick
		final boolean showOverlays = session.getLastFishCaught() != null
			|| canPlayerFish(client.getItemContainer(INVENTORY))
			|| canPlayerFish(client.getItemContainer(EQUIPMENT));

		if (!showOverlays)
		{
			currentSpot = null;
		}

		spotOverlay.setHidden(!showOverlays);
		fishingSpotMinimapOverlay.setHidden(!showOverlays);

		// Reset fishing session
		if (session.getLastFishCaught() != null)
		{
			final Duration statTimeout = Duration.ofMinutes(config.statTimeout());
			final Duration sinceCaught = Duration.between(session.getLastFishCaught(), Instant.now());

			if (sinceCaught.compareTo(statTimeout) >= 0)
			{
				currentSpot = null;
				session.reset();
			}
		}

		inverseSortSpotDistanceFromPlayer();

		final int tick = client.getTickCount();
		for (NPC npc : fishingSpots)
		{
			final int index = npc.getIndex();
			final WorldPoint loc = npc.getWorldLocation();
			final WorldPoint seenAt = seenLocations.put(index, loc);
			final Integer seenTick = seenTicks.put(index, tick);

			// seen somewhere else a moment ago: it moved now (one that was out of view could have moved any time)
			if (seenAt != null && seenTick != null && tick - seenTick <= 2 && !seenAt.equals(loc))
			{
				movedSpots.put(index, new MovedSpot(loc, Instant.now()));
			}
		}

		movedSpots.values().removeIf(spot -> Duration.between(spot.getTime(), Instant.now()).compareTo(SPOT_MOVE_MAX) >= 0);
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		final NPC npc = event.getNpc();

		if (FishingSpot.findSpot(npc.getId()) == null)
		{
			return;
		}

		fishingSpots.add(npc);
		inverseSortSpotDistanceFromPlayer();
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned npcDespawned)
	{
		final NPC npc = npcDespawned.getNpc();

		fishingSpots.remove(npc);
	}

	private void inverseSortSpotDistanceFromPlayer()
	{
		final Player player = client.getLocalPlayer();
		if (fishingSpots.isEmpty() || player == null)
		{
			return;
		}

		// academy: from the player (RuneLite's is from the camera, which this API does not give)
		final LocalPoint playerPoint = player.getLocalLocation();
		fishingSpots.sort(
			Comparator.comparingInt(
				// Negate to have the furthest first
				(NPC npc) -> -npc.getLocalLocation().distanceTo(playerPoint))
				// Order by position
				.thenComparing(NPC::getLocalLocation, Comparator.comparingInt(LocalPoint::getX)
					.thenComparingInt(LocalPoint::getY))
				// And then by id
				.thenComparingInt(NPC::getId)
		);
	}
}
