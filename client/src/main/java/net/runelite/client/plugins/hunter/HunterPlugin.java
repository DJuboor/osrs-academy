/*
 * Copyright (c) 2017, Robin Weymans <Robin.weymans@gmail.com>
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
package net.runelite.client.plugins.hunter;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: RuneLite's Hunter for this world's traps (TrapObjects). This client has no GameObjectSpawned, so each tick
 * reads the tiles by the player for a trap that was not there the tick before, and the tile of each known trap for its
 * state. A trap is the player's by RuneLite's rule (it appeared where they stood, or beside them for a deadfall) and only
 * after the world's "You begin setting up the trap.", so another hunter's next to them is not taken for theirs. Cut:
 * crab traps, maniacal monkeys and the creatures 530 has not.
 */
@Slf4j
@PluginDescriptor(
	name = "Hunter",
	description = "Show the state of your traps",
	tags = {"overlay", "skilling", "timers"}
)
public class HunterPlugin extends Plugin
{
	/** academy: TrapCreatePulse's line, sent as the player starts on a trap of any kind. */
	static final String SETTING_UP = "You begin setting up the trap.";

	/** academy: the longest a trap can take from that line to its loc, in ticks. */
	static final int SETTING_UP_TICKS = 15;

	/** academy: ticks a loaded map has to show its traps again before one that is missing counts as gone. */
	static final int RELOAD_TICKS = 3;

	/** academy: how far from the player a trap of theirs can appear, RuneLite's distance for a deadfall. */
	private static final int LAY_DISTANCE = 2;

	@Inject
	private Client client;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private TrapOverlay overlay;

	/** By the tile that shows the trap's state (a net trap's young tree). */
	@Getter
	private final Map<WorldPoint, HunterTrap> traps = new HashMap<>();

	private WorldPoint lastTickLocalPlayerLocation;

	/** academy: the freshly laid traps, anyone's, near the player at the last tick. */
	private Set<WorldPoint> laidNearby = new HashSet<>();

	private int settingUpTicks;
	private int reloadTicks;
	private int baseX, baseY;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
		overlay.updateConfig();
	}

	@Override
	protected void shutDown() throws Exception
	{
		overlayManager.remove(overlay);
		reset();
	}

	private void reset()
	{
		traps.clear();
		laidNearby.clear();
		lastTickLocalPlayerLocation = null;
		settingUpTicks = 0;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		// academy: the world takes a player's traps down as they log out
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			reset();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() == ChatMessageType.GAMEMESSAGE && SETTING_UP.equals(event.getMessage()))
		{
			settingUpTicks = SETTING_UP_TICKS;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		Player local = client.getLocalPlayer();
		if (local == null)
		{
			return;
		}

		if (baseX != client.getBaseX() || baseY != client.getBaseY())
		{
			baseX = client.getBaseX();
			baseY = client.getBaseY();
			reloadTicks = RELOAD_TICKS;
		}

		Instant now = Instant.now();
		checkTraps(now);
		checkLaid(local.getWorldLocation(), now);

		lastTickLocalPlayerLocation = local.getWorldLocation();
		settingUpTicks = Math.max(0, settingUpTicks - 1);
		reloadTicks = Math.max(0, reloadTicks - 1);
	}

	/**
	 * Iterates over all the traps that were placed by the local player, takes each one's state from its loc, and
	 * removes the trap from the collection if it is gone.
	 */
	private void checkTraps(Instant now)
	{
		Instant expire = now.minus(HunterTrap.trapTime().multipliedBy(2));

		for (Iterator<Map.Entry<WorldPoint, HunterTrap>> it = traps.entrySet().iterator(); it.hasNext(); )
		{
			Map.Entry<WorldPoint, HunterTrap> entry = it.next();
			HunterTrap trap = entry.getValue();
			WorldPoint world = entry.getKey();

			// Not within the client's viewport
			if (world.getPlane() != client.getPlane() || LocalPoint.fromWorld(client, world) == null)
			{
				// Cull very old traps
				if (trap.getPlacedOn().isBefore(expire))
				{
					it.remove();
					log.debug("Trap removed from personal trap collection due to timeout, {} left", traps.size());
				}
				continue;
			}

			// academy: a trap's tile without a trap's loc (nothing, a boulder, a young tree standing up) is a trap gone
			HunterTrap.State state = stateAt(world);
			if (state != null)
			{
				trap.setState(state, now);
			}
			else if (reloadTicks == 0)
			{
				it.remove();
				log.debug("Trap removed from personal trap collection, {} left", traps.size());
			}
		}
	}

	private HunterTrap.State stateAt(WorldPoint world)
	{
		for (TileObject object : objectsAt(world))
		{
			HunterTrap.State state = TrapObjects.state(object.getId());
			if (state != null)
			{
				return state;
			}
		}
		return null;
	}

	/**
	 * academy: the traps laid near the player since the last tick, in the place of RuneLite's GameObjectSpawned.
	 */
	private void checkLaid(WorldPoint player, Instant now)
	{
		Set<WorldPoint> laid = new HashSet<>();
		// one tile more than a trap can be away, for a step taken as it appears
		for (int dx = -LAY_DISTANCE - 1; dx <= LAY_DISTANCE + 1; dx++)
		{
			for (int dy = -LAY_DISTANCE - 1; dy <= LAY_DISTANCE + 1; dy++)
			{
				WorldPoint tile = player.dx(dx).dy(dy);
				for (TileObject object : objectsAt(tile))
				{
					TrapObjects.Laid how = TrapObjects.laid(object.getId());
					if (how == null)
					{
						continue;
					}
					laid.add(tile);
					if (settingUpTicks > 0 && !laidNearby.contains(tile) && isWherePlayerLays(how, tile, player))
					{
						add(how, object.getId(), tile, now);
					}
				}
			}
		}
		laidNearby = laid;
	}

	private boolean isWherePlayerLays(TrapObjects.Laid how, WorldPoint tile, WorldPoint player)
	{
		if (how == TrapObjects.Laid.BESIDE_PLAYER)
		{
			return player.distanceTo(tile) <= LAY_DISTANCE;
		}
		// The player steps off a trap as it is laid, so compare to the last location of the player as well
		return tile.equals(player) || tile.equals(lastTickLocalPlayerLocation);
	}

	private void add(TrapObjects.Laid how, int id, WorldPoint tile, Instant now)
	{
		WorldPoint shownAt = how == TrapObjects.Laid.NET ? treeBeside(tile, TrapObjects.treeOf(id)) : tile;
		if (shownAt == null)
		{
			return;
		}
		traps.put(shownAt, new HunterTrap(tile, now));
		settingUpTicks = 0;
		log.debug("Trap placed on {}", tile);
	}

	/**
	 * academy: the bent young tree beside a net that no other trap of the player's is tied to (RuneLite turns the net's
	 * orientation into this tile).
	 */
	private WorldPoint treeBeside(WorldPoint net, int tree)
	{
		for (WorldPoint tile : new WorldPoint[]{net.dx(1), net.dx(-1), net.dy(1), net.dy(-1)})
		{
			if (!traps.containsKey(tile) && objectsAt(tile).stream().anyMatch(o -> o.getId() == tree))
			{
				return tile;
			}
		}
		return null;
	}

	private List<TileObject> objectsAt(WorldPoint world)
	{
		return client.getTileObjects(world.getX() - client.getBaseX(), world.getY() - client.getBaseY());
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (event.getGroup().equals("hunterplugin"))
		{
			overlay.updateConfig();
		}
	}
}
