/*
 * Copyright (c) 2017, Seth <Sethtroll3@gmail.com>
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
package net.runelite.client.plugins.woodcutting;

import com.google.common.collect.ImmutableSet;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.client.util.InventoryGain;
import net.runelite.api.Constants;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.client.Notifier;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: RuneLite's Woodcutting for this world (the server's WoodcuttingListener and WoodcuttingNode). Logs are
 * counted from the world's "You get some ... logs." line. 530 has no script that gives a felled tree's timer, so a
 * tree's timer starts when the client sees its loc turn into its stump, runs the world's respawn time for those
 * online over its respawn dial (academy varps 3459, 3457), and ends when the tree is seen back on its tile.
 * Bird nests (the world drops them at the player's feet) get their tiles highlighted. Cut: Forestry, redwoods, anima
 * bark, Leprechaun's Luck and clue nests (none of them in 530), and the group gathering buff bar.
 */
@PluginDescriptor(
	name = "Woodcutting",
	description = "Show woodcutting statistics and/or bird nest notifications",
	tags = {"birds", "nest", "notifications", "overlay", "skilling", "wc"},
	enabledByDefault = false
)
public class WoodcuttingPlugin extends Plugin
{
	// academy: this world's hatchet animations (SkillingTool): bronze to rune, dragon, inferno adze, Stealing Creations' hatchets
	static final Set<Integer> WOODCUTTING_ANIMS = ImmutableSet.of(
		879, 877, 875, 873, 871, 869, 867, 2846, 10251, 10603, 10604, 10605, 10606, 10607
	);

	private static final Pattern WOOD_CUT_PATTERN = Pattern.compile("You get (?:some|an)[\\w ]+(?:logs?|mushrooms)\\.");

	// academy: this world's nests (BirdNest): seed, ring, red, green and blue egg, raven, Wyson's
	private static final Set<Integer> NESTS = ImmutableSet.of(5070, 5071, 5072, 5073, 5074, 7413, 11966);

	/** academy: the server's respawn dial in hundredths (RespawnDial), 0 from a world that doesn't send it. */
	static final int RESPAWN_DIAL_VARP = 3457;

	/** academy: how many the server counts online for a respawn, its bots too (RespawnDial), 0 from a world that doesn't send it. */
	static final int ONLINE_VARP = 3459;

	@Inject
	private Notifier notifier;

	@Inject
	private Client client;

	private final InventoryGain cut = new InventoryGain();

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private WoodcuttingOverlay overlay;

	@Inject
	private WoodcuttingSceneOverlay treesOverlay;

	@Inject
	private WoodcuttingConfig config;

	@Getter
	@Nullable
	private WoodcuttingSession session;

	@Getter(AccessLevel.PACKAGE)
	private final List<TreeRespawn> respawns = new ArrayList<>();

	/** academy: the bird nests on the ground, a tile once for each nest id on it. */
	@Getter(AccessLevel.PACKAGE)
	private final List<WorldPoint> nests = new ArrayList<>();

	/** academy: the tree or stump last seen on each tile, to see a tree felled. */
	private final Map<WorldPoint, Integer> trees = new HashMap<>();

	void resetSession()
	{
		session = null;
	}

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(overlay);
		overlayManager.add(treesOverlay);
	}

	@Override
	protected void shutDown() throws Exception
	{
		overlayManager.remove(overlay);
		overlayManager.remove(treesOverlay);
		respawns.clear();
		nests.clear();
		trees.clear();
		session = null;
	}

	@Subscribe
	public void onGameTick(GameTick gameTick)
	{
		for (int n = cut.tick(client); n > 0 && session != null; n--)
		{
			session.incrementLogsCut();
		}
		respawns.removeIf(TreeRespawn::isExpired);
		checkTrees();

		Player local = client.getLocalPlayer();
		if (session == null || session.getLastChopping() == null || local == null)
		{
			return;
		}

		if (WOODCUTTING_ANIMS.contains(local.getAnimation()))
		{
			session.setLastChopping();
			return;
		}

		Duration statTimeout = Duration.ofMinutes(config.statTimeout());
		Duration sinceCut = Duration.between(session.getLastChopping(), Instant.now());

		if (sinceCut.compareTo(statTimeout) >= 0)
		{
			session.setActive(false);
		}
	}

	/**
	 * academy: RuneLite starts a timer from the felled tree's overlay timer script; 530 has none, so a tile whose
	 * tree has become its stump since the last tick starts one here.
	 */
	private void checkTrees()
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
					if (!Tree.isTreeOrStump(id))
					{
						continue;
					}

					// the stump's centre from its first tile, in half tiles: its size less one
					LocalPoint min = LocalPoint.fromScene(x, y);
					LocalPoint centre = object.getLocalLocation();
					int lenX = (centre.getX() - min.getX()) / Perspective.LOCAL_HALF_TILE_SIZE;
					int lenY = (centre.getY() - min.getY()) / Perspective.LOCAL_HALF_TILE_SIZE;
					treeSeen(WorldPoint.fromScene(client, x, y, plane), id, lenX, lenY, dial, online);
				}
			}
		}
	}

	/**
	 * academy: a tree or stump seen on a tile this tick. A tree that has become its stump starts a timer of its
	 * respawn time over the world's respawn dial (in hundredths, 0 for none); a tree standing on a tile ends the tile's
	 * timer at once, whatever the estimate said.
	 */
	void treeSeen(WorldPoint worldPoint, int id, int lenX, int lenY, int dial, int online)
	{
		Integer before = trees.put(worldPoint, id);
		if (Tree.isTree(id))
		{
			respawns.removeIf(r -> r.getWorldLocation().equals(worldPoint));
			return;
		}

		int ticks = before == null ? -1 : Tree.respawnTicks(before, id, online);
		if (ticks > 0)
		{
			int scaled = dial > 0 ? Math.max(1, Math.round(ticks * 100f / dial)) : ticks;
			respawns.add(new TreeRespawn(worldPoint, lenX, lenY, Instant.now(), scaled * Constants.GAME_TICK_LENGTH));
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}

		final var msg = event.getMessage();

		if (WOOD_CUT_PATTERN.matcher(msg).matches())
		{
			if (session == null)
			{
				session = new WoodcuttingSession();
			}

			session.setLastChopping();
			cut.message(); // counted at the tick: a batch's logs (InventoryGain)
		}

		if (msg.contains("A bird's nest falls out of the tree") && config.showNestNotification())
		{
			notifier.notify("A bird nest has spawned!");
		}
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned itemSpawned)
	{
		if (NESTS.contains(itemSpawned.getItem().getId()))
		{
			nests.add(itemSpawned.getTile().getWorldLocation());
		}
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned itemDespawned)
	{
		if (NESTS.contains(itemDespawned.getItem().getId()))
		{
			nests.remove(itemDespawned.getTile().getWorldLocation());
		}
	}

	@Subscribe
	public void onGameStateChanged(final GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGIN_SCREEN:
			case HOPPING:
				respawns.clear();
				nests.clear();
				// fallthrough
			case LOADING:
				trees.clear();
				break;
		}
	}
}
