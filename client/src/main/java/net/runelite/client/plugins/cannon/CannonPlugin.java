/*
 * Copyright (c) 2016-2018, Seth <Sethtroll3@gmail.com>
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
package net.runelite.client.plugins.cannon;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.inject.Inject;
import lombok.Getter;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.Notifier;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.Text;

/**
 * academy: RuneLite's Cannon for this world (the server's dwarfcannon.dmc). 530's world keeps the cannon in no varp,
 * so it is followed from what the client sees: the cannon is the loc 6 nearest the player after "You add the
 * furnace.", its balls are the load lines ("You load the cannon with N cannonballs.", "already full(y) loaded" = 30)
 * less one per cannonball projectile (spotanim 53) leaving its centre tile, and it is gone with "You pick up the
 * cannon.", "Your cannon has decayed!" / "been destroyed!" or a logout (the world clears it). A cannon holds 30. The
 * out-of-ammo notification is cut (the world already says it in the chat, which is where this client's notifications
 * go); the low-ammo one stays.
 */
@PluginDescriptor(
	name = "Cannon",
	description = "Show information about cannon placement and/or amount of cannonballs",
	tags = {"combat", "notifications", "ranged", "overlay"}
)
public class CannonPlugin extends Plugin
{
	static final int MAX_OVERLAY_DISTANCE = 4100;

	static final int CANNONBALL = 2;
	static final int MAX_CANNONBALLS = 30;
	private static final int CANNON_LOC = 6;
	private static final int CANNONBALL_SPOTANIM = 53;
	// the base, stand, barrels and furnace
	private static final int[] CANNON_PARTS = {6, 8, 10, 12};
	private static final int INVENTORY = 93;
	// ticks to look for the cannon's loc after the furnace line
	private static final int FIND_TICKS = 5;

	private static final Pattern LOAD = Pattern.compile("You load the cannon with (\\d+) cannonballs?\\.");

	private CannonCounter counter;
	private boolean cannonBallNotificationSent;

	@Getter
	private int cballsLeft;

	@Getter
	private boolean cannonPlaced;

	/** academy: its centre tile (the world fires from it). */
	@Getter
	private WorldPoint cannonPosition;

	@Getter
	private final List<WorldPoint> spotPoints = new ArrayList<>();

	private int findTicks;
	private int lastProjectileCycle;

	@Inject
	private ItemManager itemManager;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private Notifier notifier;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private CannonOverlay cannonOverlay;

	@Inject
	private CannonSpotOverlay cannonSpotOverlay;

	@Inject
	private CannonConfig config;

	@Inject
	private Client client;

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(cannonOverlay);
		overlayManager.add(cannonSpotOverlay);
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			updateSpots();
		}
	}

	@Override
	protected void shutDown() throws Exception
	{
		cannonSpotOverlay.setHidden(true);
		overlayManager.remove(cannonOverlay);
		overlayManager.remove(cannonSpotOverlay);
		clearCannon();
		spotPoints.clear();
	}

	/** academy: RuneLite's onItemContainerChanged, looked at each tick. */
	private void checkInventory()
	{
		boolean hasAll = false;

		ItemContainer inventory = client.getItemContainer(INVENTORY);
		if (!cannonPlaced && inventory != null)
		{
			int found = 0;
			for (Item item : inventory.getItems())
			{
				for (int i = 0; i < CANNON_PARTS.length; i++)
				{
					if (item != null && item.getId() == CANNON_PARTS[i])
					{
						found |= 1 << i;
					}
				}
			}
			hasAll = found == (1 << CANNON_PARTS.length) - 1;
		}

		cannonSpotOverlay.setHidden(!hasAll);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (event.getGroup().equals("cannon"))
		{
			if (!config.showInfobox())
			{
				removeCounter();
			}
			else
			{
				if (cannonPlaced)
				{
					addCounter();
				}
			}
		}

	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged gameStateChanged)
	{
		if (gameStateChanged.getGameState() == GameState.LOGIN_SCREEN || gameStateChanged.getGameState() == GameState.HOPPING)
		{
			clearCannon(); // the world picks the cannon up for you at logout (DMCHandler.logout)
		}
		if (gameStateChanged.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}

		updateSpots();
	}

	private void updateSpots()
	{
		spotPoints.clear();
		for (WorldPoint spot : CannonSpots.getCannonSpots())
		{
			if (WorldPoint.isInScene(client, spot.getX(), spot.getY()))
			{
				spotPoints.add(spot);
			}
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		checkInventory();
		if (findTicks > 0)
		{
			findTicks--;
			findCannon();
		}
		countShots();
	}

	/** academy: the cannon built after the furnace line: the nearest loc 6 to the player. */
	private void findCannon()
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldPoint at = player.getWorldLocation();
		TileObject nearest = null;
		for (TileObject object : client.getTileObjects())
		{
			if (object.getId() == CANNON_LOC && object.getWorldLocation().distanceTo(at) <= 3
				&& (nearest == null || object.getWorldLocation().distanceTo(at) < nearest.getWorldLocation().distanceTo(at)))
			{
				nearest = object;
			}
		}
		if (nearest != null)
		{
			findTicks = 0;
			cannonPosition = nearest.getWorldLocation();
			cannonPlaced = true;
			cballsLeft = 0;
			cannonBallNotificationSent = false;
			lastProjectileCycle = client.getGameCycle();
			addCounter();
		}
	}

	/** academy: RuneLite's ROCKTHROWER varp: one ball a cannonball projectile from the cannon's centre. */
	private void countShots()
	{
		if (!cannonPlaced || cannonPosition == null)
		{
			return;
		}
		LocalPoint centre = LocalPoint.fromWorld(client, cannonPosition);
		if (centre == null)
		{
			return;
		}
		int newest = lastProjectileCycle;
		int shots = 0;
		for (Projectile p : client.getProjectiles())
		{
			if (p.getId() == CANNONBALL_SPOTANIM && p.getStartCycle() > lastProjectileCycle
				&& Math.abs(p.getX1() - centre.getX()) <= 128 && Math.abs(p.getY1() - centre.getY()) <= 128)
			{
				shots++;
				newest = Math.max(newest, p.getStartCycle());
			}
		}
		lastProjectileCycle = newest;
		if (shots > 0)
		{
			setCballsLeft(Math.max(0, cballsLeft - shots));
		}
	}

	/** academy: RuneLite's onVarbitChanged for the ROCKTHROWER varp. */
	private void setCballsLeft(int value)
	{
		int old = cballsLeft;
		cballsLeft = value;

		if (cballsLeft > old)
		{
			cannonBallNotificationSent = false;
		}

		if (!cannonBallNotificationSent && cballsLeft > 0 && config.lowWarningThreshold() >= cballsLeft)
		{
			if (config.showCannonNotifications())
			{
				notifier.notify(String.format("Your cannon has %d cannon balls remaining!", cballsLeft));
			}
			cannonBallNotificationSent = true;
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE) // academy: 530 has no SPAM type
		{
			return;
		}

		String message = Text.removeTags(event.getMessage());
		Matcher load = LOAD.matcher(message);
		if (message.equals("You add the furnace."))
		{
			findTicks = FIND_TICKS;
		}
		else if (load.matches() && cannonPlaced)
		{
			setCballsLeft(Math.min(MAX_CANNONBALLS, cballsLeft + Integer.parseInt(load.group(1))));
		}
		else if (message.startsWith("Your cannon is already full") && cannonPlaced)
		{
			setCballsLeft(MAX_CANNONBALLS);
		}
		else if (message.equals("Your cannon has run out of ammo!") || message.equals("Your cannon is out of cannonballs."))
		{
			cballsLeft = 0;
		}
		else if (message.equals("You pick up the cannon.") || message.equals("Your cannon has decayed!")
			|| message.equals("Your cannon has been destroyed!"))
		{
			clearCannon();
		}
	}

	private void clearCannon()
	{
		cannonPlaced = false;
		cannonPosition = null;
		cannonBallNotificationSent = false;
		cballsLeft = 0;
		findTicks = 0;
		removeCounter();
	}

	Color getStateColor()
	{
		if (cballsLeft > 15)
		{
			return Color.green;
		}
		else if (cballsLeft > 5)
		{
			return Color.orange;
		}

		return Color.red;
	}

	private void addCounter()
	{
		if (!config.showInfobox() || !cannonPlaced || counter != null)
		{
			return;
		}

		counter = new CannonCounter(itemManager.getImage(CANNONBALL, 1, false), this);
		counter.setTooltip("Cannonballs");

		infoBoxManager.addInfoBox(counter);
	}

	private void removeCounter()
	{
		if (counter == null)
		{
			return;
		}

		infoBoxManager.removeInfoBox(counter);
		counter = null;
	}

	/**
	 * academy: how many times a turn the cannon fires at an NPC this far from its centre: the arcs of the server's
	 * DMCRevolution that see it (each fires at the first NPC it sees).
	 */
	static int hitsPerTurn(int dx, int dy)
	{
		int hits = 0;
		hits += dy > 0 && Math.abs(dx) <= dy ? 1 : 0; // north
		hits += dy > 0 && dx > 0 ? 1 : 0; // north-east
		hits += dx > 0 && Math.abs(dy) <= dx ? 1 : 0; // east
		hits += dy < 0 && dx > 0 ? 1 : 0; // south-east
		hits += dy < 0 && Math.abs(dx) <= -dy ? 1 : 0; // south
		hits += dy < 0 && dx < 0 ? 1 : 0; // south-west
		hits += dx < 0 && Math.abs(dy) <= -dx ? 1 : 0; // west
		hits += dy > 0 && dx < 0 ? 1 : 0; // north-west
		return hits;
	}
}
