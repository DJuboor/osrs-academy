/*
 * Copyright (c) 2018, Seth <Sethtroll3@gmail.com>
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
package net.runelite.client.plugins.barrows;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import javax.inject.Inject;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.TileObject;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxPriority;
import net.runelite.client.ui.overlay.infobox.Timer;
import net.runelite.client.util.QuantityFormatter;
import org.apache.commons.lang3.ArrayUtils;

/**
 * academy: RuneLite's Barrows Brothers for this world (the server's content.minigame.barrows). The brothers killed are
 * bits of varp 453; the puzzle (interface 25) shows the answers on components 2, 3 and 5 and the sequence on 6 to 8, the
 * right answer's model being the first sequence model's id less 3 (BarrowsPuzzle), as OSRS's; the reward chest is
 * interface 364 (its items on component 4). The world drains prayer every 30 ticks of its own clock (not from when you
 * entered, as OSRS), so the timer starts on entering the crypts and is set again whenever a drain is seen (prayer
 * dropping 8 or more in a tick). There are no widget hooks here (WidgetLoaded, BeforeRender): the interfaces are looked
 * at each tick. 530's overlay has only the kill count, which the brothers' panel shows in its place while the plugin is on
 * (rt4.AcademyBarrowsOverlay), as RuneLite hides OSRS's barrows widgets for it. The tunnel doors are
 * multilocs (6716-6731 and 6735-6750) on varbits 469-484, bits 10-25 of varp 452 that the world shuffles
 * (BarrowsActivityPlugin.shuffleCatacombs): 0 shows the door with "Open" (6714, 6733), 1 the locked one with no options
 * (6715, 6734), so the client knows each door's state as RuneLite's did from the door's impostor.
 */
@PluginDescriptor(
	name = "Barrows Brothers",
	description = "Show helpful information for the Barrows minigame",
	tags = {"combat", "minigame", "bosses", "pve", "pvm"}
)
public class BarrowsPlugin extends Plugin
{
	private static final int PUZZLE_INTERFACE = 25;
	private static final int[] POSSIBLE_SOLUTIONS = {
		PUZZLE_INTERFACE << 16 | 2,
		PUZZLE_INTERFACE << 16 | 3,
		PUZZLE_INTERFACE << 16 | 5
	};
	private static final int PUZZLE_FIRST = PUZZLE_INTERFACE << 16 | 6;

	private static final int REWARD_INTERFACE = 364;
	private static final int REWARD_ITEMS = REWARD_INTERFACE << 16 | 4;

	// the server's BarrowsActivityPlugin: a drain every 30 ticks of at least 8 points
	private static final int PRAYER_DRAIN_TICKS = 30;
	private static final int PRAYER_DRAIN_MIN = 8;
	private static final int CRYPT_REGION_ID = 14231;
	private static final int BARROWS_REGION_ID = 14131;

	/** The tunnel doors' varp and their two runs of multiloc ids, each door n on bit 10 + n. */
	static final int DOORS_VARP = 452;
	private static final int DOORS_A = 6716, DOORS_B = 6735, DOORS = 16, DOOR_FIRST_BIT = 10;

	/** The tunnel doors in the scene, found each tick in the crypt. */
	@Getter
	private final java.util.List<TileObject> doors = new java.util.ArrayList<>();

	private Timer barrowsPrayerDrainTimer;
	private int drainTicks;
	private int lastPrayer = -1;

	/** The right answer's component, -1 with no puzzle open. */
	@Getter
	private int puzzleAnswer = -1;

	private boolean chestValued;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private BarrowsOverlay barrowsOverlay;

	@Inject
	private BarrowsBrotherSlainOverlay brotherOverlay;

	@Inject
	private BarrowsDoorOverlay doorOverlay;

	@Inject
	private Client client;

	@Inject
	private ItemManager itemManager;

	@Inject
	private SkillIconManager skillIconManager;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private BarrowsConfig config;

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(barrowsOverlay);
		overlayManager.add(brotherOverlay);
		overlayManager.add(doorOverlay);
		rt4.AcademyBarrowsOverlay.panel = true; // the panel shows the kill count; 530's is hidden
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(barrowsOverlay);
		overlayManager.remove(brotherOverlay);
		overlayManager.remove(doorOverlay);
		rt4.AcademyBarrowsOverlay.panel = false;
		puzzleAnswer = -1;
		doors.clear();
		stopPrayerDrainTimer();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (event.getGroup().equals("barrows") && !config.showPrayerDrainTimer())
		{
			stopPrayerDrainTimer();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			stopPrayerDrainTimer();
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		boolean isInCrypt = isInCrypt();
		if (!isInCrypt && barrowsPrayerDrainTimer != null)
		{
			stopPrayerDrainTimer();
		}
		else if (isInCrypt && barrowsPrayerDrainTimer == null)
		{
			startPrayerDrainTimer();
		}
		else if (barrowsPrayerDrainTimer != null)
		{
			updatePrayerDrainTimer();
		}

		doors.clear();
		if (isInCrypt && config.showDoors())
		{
			for (TileObject object : client.getTileObjects())
			{
				if (doorBit(object.getId()) >= 0)
				{
					doors.add(object);
				}
			}
		}

		updatePuzzleAnswer();
		if (config.showChestValue())
		{
			valueChest();
		}
	}

	/** academy: RuneLite's onWidgetLoaded for the puzzle, each tick. */
	private void updatePuzzleAnswer()
	{
		puzzleAnswer = -1;
		if (client.getComponentBounds(PUZZLE_INTERFACE << 16) == null)
		{
			return;
		}

		final int answer = client.getComponentModelId(PUZZLE_FIRST) - 3;
		for (int puzzleComponent : POSSIBLE_SOLUTIONS)
		{
			if (client.getComponentModelId(puzzleComponent) == answer)
			{
				puzzleAnswer = puzzleComponent;
				break;
			}
		}
	}

	/** academy: RuneLite's onWidgetLoaded for the reward chest: once per opening, when its items are in. */
	private void valueChest()
	{
		if (!isInCrypt() || client.getComponentBounds(REWARD_INTERFACE << 16) == null)
		{
			chestValued = false;
			return;
		}
		if (chestValued)
		{
			return;
		}

		long chestPrice = 0;
		boolean any = false;
		for (int i = 0; i < 12; i++)
		{
			WidgetItem item = client.getWidgetItem(REWARD_ITEMS, i);
			if (item == null || item.getId() < 0)
			{
				continue;
			}
			any = true;
			chestPrice += (long) itemManager.getItemPrice(item.getId()) * item.getQuantity();
		}
		if (!any)
		{
			return;
		}
		chestValued = true;
		rt4.AcademyRuneLite.gameMessage("Your chest is worth around " + QuantityFormatter.formatNumber(chestPrice) + " coins.");
	}

	/** The bit of varp 452 a tunnel door's state is, or -1 for a loc that isn't one. */
	static int doorBit(int locId)
	{
		for (int first : new int[]{DOORS_A, DOORS_B})
		{
			if (locId >= first && locId < first + DOORS)
			{
				return DOOR_FIRST_BIT + locId - first;
			}
		}
		return -1;
	}

	/** Whether a tunnel door is locked, by varp 452 (its bit set: the door without "Open"). */
	static boolean isDoorLocked(int locId, int varp)
	{
		return (varp >> doorBit(locId) & 1) != 0;
	}

	private void startPrayerDrainTimer()
	{
		if (config.showPrayerDrainTimer())
		{
			assert barrowsPrayerDrainTimer == null;
			drainTicks = PRAYER_DRAIN_TICKS;
			lastPrayer = client.getBoostedSkillLevel(Skill.PRAYER);
			final Timer loopTimer = new Timer(
				(long) PRAYER_DRAIN_TICKS * Constants.GAME_TICK_LENGTH,
				ChronoUnit.MILLIS,
				skillIconManager.getSkillImage(Skill.PRAYER, true),
				this)
			{
				@Override
				public boolean cull()
				{
					return false; // a loop: set again each drain
				}
			};

			loopTimer.setPriority(InfoBoxPriority.MED);
			loopTimer.setTooltip("Prayer Drain");

			infoBoxManager.addInfoBox(loopTimer);
			barrowsPrayerDrainTimer = loopTimer;
		}
	}

	/** academy: RuneLite's LoopTimer, counted in ticks and set again when a drain is seen. */
	private void updatePrayerDrainTimer()
	{
		int prayer = client.getBoostedSkillLevel(Skill.PRAYER);
		boolean drained = lastPrayer - prayer >= PRAYER_DRAIN_MIN;
		lastPrayer = prayer;
		if (--drainTicks <= 0 || drained)
		{
			drainTicks = PRAYER_DRAIN_TICKS;
		}
		barrowsPrayerDrainTimer.updateDuration(Duration.ofMillis((long) drainTicks * Constants.GAME_TICK_LENGTH));
	}

	private void stopPrayerDrainTimer()
	{
		infoBoxManager.removeInfoBox(barrowsPrayerDrainTimer);
		barrowsPrayerDrainTimer = null;
	}

	private boolean isInCrypt()
	{
		Player localPlayer = client.getLocalPlayer();
		return localPlayer != null && localPlayer.getWorldLocation().getRegionID() == CRYPT_REGION_ID;
	}

	boolean isBarrowsLoaded()
	{
		return ArrayUtils.contains(client.getMapRegions(), BARROWS_REGION_ID);
	}
}
