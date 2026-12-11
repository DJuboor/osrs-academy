/*
 * Copyright (c) 2018, Seth <Sethtroll3@gmail.com>
 * Copyright (c) 2019, Brandon White <bmwqg@live.com>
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
package net.runelite.client.plugins.blastfurnace;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;

/**
 * academy: RuneLite's Blast Furnace for this world's (the server's content.minigame.blastfurnace). The belt (9100) and
 * the dispenser (9093 to 9096) are found among the scene's locs each tick (no object spawn events); the dispenser's
 * state is varbit 936 as OSRS's (0 nothing, 1 bars hot, 2 cooling, 3 ready). The world sends no varbits for ore in the
 * furnace, so the overlay shows the ore you put on the belt instead: the world makes an NPC of each lot of ore at the
 * belt's start (1942, 4966), and the inventory's drop that tick is its amount, until the NPC reaches the furnace. The
 * bars are the dispenser's varbits as last seen there. In place of the coffer (none here) the furnace's state: the
 * stove's heat (its loc: cold, warm, hot), the temperature the gauge (interface 30) last showed (its needle's animation
 * is 2452 plus the temperature; bars are made between 51 and 66), the coal still needed (varbit 940) and which parts
 * are broken (their locs). The fee timer starts when you go down having been offered the fee at the stairs.
 */
@PluginDescriptor(
	name = "Blast Furnace",
	description = "Show helpful information for the Blast Furnace minigame",
	tags = {"minigame", "overlay", "skilling", "smithing"}
)
public class BlastFurnacePlugin extends Plugin
{
	static final int REGION = 7757;
	static final int DISPENSER_STATE = 936;
	static final int COAL_NEEDED = 940;
	private static final int CONVEYOR_BELT = 9100;
	private static final int[] BAR_DISPENSER = {9093, 9094, 9095, 9096};
	private static final int STOVE_COLD = 9085, STOVE_WARM = 9086, STOVE_HOT = 9087;
	private static final Map<Integer, String> BROKEN = Map.of(9103, "Belt", 9105, "Cog", 9117, "Pot pipe", 9121, "Pump pipe");
	private static final WorldPoint ORE_START = new WorldPoint(1942, 4966, 0);
	/** The ore NPCs on the belt (BlastFurnace.getNpcForOre) and their ores. */
	static final Map<Integer, Integer> ORE_NPCS = Map.of(
		2554, 438, 2555, 436, 2556, 440, 2557, 447, 2558, 449, 2559, 451, 2560, 442, 2561, 444, 2562, 453);
	private static final int TEMP_GAUGE = 30;
	private static final int TEMP_NEEDLE = TEMP_GAUGE << 16 | 4;
	private static final int TEMP_ANIM_BASE = 2452;
	private static final int[] MESSAGE_BOXES = {210, 211, 212, 213, 214};
	private static final int FEE_OFFER_TICKS = 50;

	@Getter(AccessLevel.PACKAGE)
	private TileObject conveyorBelt;

	@Getter(AccessLevel.PACKAGE)
	private TileObject barDispenser;

	/** The stove's heat: "Cold", "Warm" or "Hot", null when not in sight. */
	@Getter(AccessLevel.PACKAGE)
	private String stove;

	/** The parts the scene shows broken. */
	@Getter(AccessLevel.PACKAGE)
	private final java.util.List<String> broken = new java.util.ArrayList<>();

	/** The temperature the gauge last showed, -1 before it's been read. */
	@Getter(AccessLevel.PACKAGE)
	private int temperature = -1;

	/** Your ore on the belt by NPC index: ore item and amount. */
	private final Map<Integer, int[]> belt = new LinkedHashMap<>();
	private final Map<Integer, NPC> spawnedAtStart = new HashMap<>();
	private Map<Integer, Integer> lastOres = new HashMap<>();

	private ForemanTimer foremanTimer;
	private int feeOfferedTick = -1;
	private boolean inside;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private BlastFurnaceOverlay overlay;

	@Inject
	private BlastFurnaceCofferOverlay cofferOverlay;

	@Inject
	private BlastFurnaceClickBoxOverlay clickBoxOverlay;

	@Inject
	private Client client;

	@Inject
	private ItemManager itemManager;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Override
	protected void startUp() throws Exception
	{
		overlayManager.add(overlay);
		overlayManager.add(cofferOverlay);
		overlayManager.add(clickBoxOverlay);
	}

	@Override
	protected void shutDown()
	{
		infoBoxManager.removeIf(ForemanTimer.class::isInstance);
		overlayManager.remove(overlay);
		overlayManager.remove(cofferOverlay);
		overlayManager.remove(clickBoxOverlay);
		conveyorBelt = null;
		barDispenser = null;
		foremanTimer = null;
		belt.clear();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOADING)
		{
			conveyorBelt = null;
			barDispenser = null;
		}
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		NPC npc = event.getNpc();
		if (ORE_NPCS.containsKey(npc.getId()) && ORE_START.equals(npc.getWorldLocation()))
		{
			spawnedAtStart.put(npc.getIndex(), npc);
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		belt.remove(event.getNpc().getIndex());
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		Player player = client.getLocalPlayer();
		boolean nowInside = player != null && player.getWorldLocation().getRegionID() == REGION;
		if (nowInside && !inside && feeOfferedTick >= 0 && client.getTickCount() - feeOfferedTick <= FEE_OFFER_TICKS
			&& client.getRealSkillLevel(Skill.SMITHING) < 60)
		{
			infoBoxManager.removeIf(ForemanTimer.class::isInstance);
			foremanTimer = new ForemanTimer(this, itemManager);
			infoBoxManager.addInfoBox(foremanTimer);
			feeOfferedTick = -1;
		}
		inside = nowInside;
		if (feeOffered())
		{
			feeOfferedTick = client.getTickCount();
		}

		if (!nowInside)
		{
			conveyorBelt = null;
			barDispenser = null;
			stove = null;
			broken.clear();
			belt.clear();
			spawnedAtStart.clear();
			lastOres = oreCounts();
			return;
		}

		scanLocs();
		readGauge();
		trackBelt();
	}

	/** Your ore on the belt, by ore item. */
	Map<Integer, Integer> oreOnBelt()
	{
		Map<Integer, Integer> ores = new LinkedHashMap<>();
		for (int[] lot : belt.values())
		{
			ores.merge(lot[0], lot[1], Integer::sum);
		}
		return ores;
	}

	/** The dispenser's state as the overlay words it. */
	static String dispenser(int state)
	{
		switch (state)
		{
			case 1:
				return "Bars hot";
			case 2:
				return "Cooling";
			case 3:
				return "Bars ready";
			default:
				return "Empty";
		}
	}

	/** The temperature a gauge needle animation shows, -1 if it isn't one. */
	static int temperature(int animation)
	{
		int t = animation - TEMP_ANIM_BASE;
		return t >= 0 && t <= 100 ? t : -1;
	}

	private void scanLocs()
	{
		conveyorBelt = null;
		barDispenser = null;
		stove = null;
		broken.clear();
		for (TileObject object : client.getTileObjects())
		{
			int id = object.getId();
			if (id == CONVEYOR_BELT)
			{
				conveyorBelt = object;
			}
			else if (id >= BAR_DISPENSER[0] && id <= BAR_DISPENSER[BAR_DISPENSER.length - 1])
			{
				barDispenser = object;
			}
			else if (id == STOVE_COLD || id == STOVE_WARM || id == STOVE_HOT)
			{
				stove = id == STOVE_HOT ? "Hot" : id == STOVE_WARM ? "Warm" : "Cold";
			}
			else if (BROKEN.containsKey(id) && !broken.contains(BROKEN.get(id)))
			{
				broken.add(BROKEN.get(id));
			}
		}
	}

	private void readGauge()
	{
		if (client.getComponentBounds(TEMP_GAUGE << 16) == null)
		{
			return;
		}
		rt4.Component needle = rt4.InterfaceList.getComponent(TEMP_NEEDLE);
		if (needle != null)
		{
			int t = temperature(needle.modelSeqId);
			if (t >= 0)
			{
				temperature = t;
			}
		}
	}

	/** An NPC of ore that appeared at the belt's start, the tick your inventory lost that ore, is your lot. */
	private void trackBelt()
	{
		Map<Integer, Integer> ores = oreCounts();
		for (NPC npc : spawnedAtStart.values())
		{
			int ore = ORE_NPCS.get(npc.getId());
			int put = lastOres.getOrDefault(ore, 0) - ores.getOrDefault(ore, 0);
			if (put > 0)
			{
				belt.put(npc.getIndex(), new int[]{ore, put});
			}
		}
		spawnedAtStart.clear();
		lastOres = ores;
	}

	private Map<Integer, Integer> oreCounts()
	{
		Map<Integer, Integer> counts = new HashMap<>();
		ItemContainer inventory = client.getItemContainer(93);
		if (inventory != null)
		{
			for (Item item : inventory.getItems())
			{
				if (ORE_NPCS.containsValue(item.getId()))
				{
					counts.merge(item.getId(), item.getQuantity(), Integer::sum);
				}
			}
		}
		return counts;
	}

	/** academy: the stairs' fee offer (RuneLite reads the foreman's dialogue). */
	private boolean feeOffered()
	{
		for (int group : MESSAGE_BOXES)
		{
			if (client.getComponentBounds(group << 16) == null)
			{
				continue;
			}
			for (int child = 1; child <= 6; child++)
			{
				String text = rt4.AcademyRuneLiteClient.componentText(group << 16 | child);
				if (text != null && text.contains("pay the entrance fee"))
				{
					return true;
				}
			}
		}
		return false;
	}
}
