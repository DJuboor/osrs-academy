/*
 * Copyright (c) 2017, Tyler <https://github.com/tylerthardy>
 * Copyright (c) 2018, Shaun Dreclin <shaundreclin@gmail.com>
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
package net.runelite.client.plugins.skillingtask;

import com.google.common.base.Strings;
import java.awt.Color;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import javax.annotation.Nullable;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.npcoverlay.HighlightedNpc;
import net.runelite.client.game.npcoverlay.NpcOverlayService;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;

/**
 * academy: RuneLite's Slayer plugin (as this client's, plugins.slayer) for the Skilling master's tasks, and a panel of what the
 * task needs. The world sends the task in varp 3592 and the points and streak in 3593 at login and at every change
 * (the server's content.skill.SkillingTaskVarps), so nothing is read from the chat. The task last seen is kept in the
 * account's profile, as Slayer's: at login only a task that changed since brings the infobox up, and its start count is kept.
 */
@PluginDescriptor(
	name = "Skilling Slayer",
	description = "Show additional skilling task related information",
	tags = {"skilling", "notifications", "overlay", "tasks", "gatherer", "master"}
)
public class SkillingSlayerPlugin extends Plugin
{
	static final int TASK_VARP = 3592;
	static final int POINTS_VARP = 3593;
	static final Color TITLE = new Color(255, 119, 0);

	/** How far off an object is highlighted, in local units: as far as the scene draws trees (25 tiles). */
	private static final int RANGE = 25 * 128;

	private static final int INVENTORY = 93;
	private static final int EQUIPMENT = 94;

	/** The Skilling master's outfit: worn whole, it helps on task (the server's content.skill.GatherersOutfit.extra). */
	private static final Set<String> OUTFIT = Set.of("Gatherer's hat", "Gatherer's top", "Gatherer's legs", "Gatherer's boots");

	@Inject
	private Client client;

	@Inject
	private SkillingSlayerConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private SkillingItemOverlay itemOverlay;

	@Inject
	private SkillingPanelOverlay panelOverlay;

	@Inject
	private SkillingObjectOverlay objectOverlay;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private NpcOverlayService npcOverlayService;

	/** The task's target, null with no task. */
	@Getter(AccessLevel.PACKAGE)
	@Nullable
	private SkillingTarget target;

	@Getter(AccessLevel.PACKAGE)
	private int amount;

	private int initialAmount;
	private int points;
	private int streak;

	/** Which of the target's needs are on the toolbelt, a bit each. */
	private int belt;

	/** The names of what is carried and worn (no notes), while the panel is up. */
	private Set<String> carried = Set.of();

	private boolean outfit;

	/** The task's rocks, trees or stalls in the scene, while they are highlighted. */
	@Getter(AccessLevel.PACKAGE)
	private final List<TileObject> objects = new ArrayList<>();

	private TaskCounter counter;

	/** When the task last changed or was checked: the infobox and panel are up for the config's expiry from then. */
	private Instant infoTimer;

	/** Whether the account's stored task has been read since login. */
	private boolean loaded;

	private final Function<NPC, HighlightedNpc> isTarget = (n) ->
	{
		if ((config.highlightHull() || config.highlightTile() || config.highlightOutline()) && SkillingSpots.npcs(target).contains(n.getId()))
		{
			Color color = config.getTargetColor();
			return HighlightedNpc.builder()
				.npc(n)
				.highlightColor(color)
				.fillColor(ColorUtil.colorWithAlpha(color, color.getAlpha() / 12))
				.hull(config.highlightHull())
				.tile(config.highlightTile())
				.outline(config.highlightOutline())
				.build();
		}
		return null;
	};

	@Override
	protected void startUp()
	{
		npcOverlayService.registerHighlighter(isTarget);
		overlayManager.add(itemOverlay);
		overlayManager.add(panelOverlay);
		overlayManager.add(objectOverlay);
	}

	@Override
	protected void shutDown()
	{
		npcOverlayService.unregisterHighlighter(isTarget);
		overlayManager.remove(itemOverlay);
		overlayManager.remove(panelOverlay);
		overlayManager.remove(objectOverlay);
		reset();
	}

	private void reset()
	{
		loaded = false;
		target = null;
		amount = 0;
		infoTimer = null;
		carried = Set.of();
		objects.clear();
		removeCounter();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGIN_SCREEN:
				reset();
				break;
			case LOADING:
				objects.clear();
				break;
		}
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		load();
	}

	/** The account's task as this client last saw it. */
	private void load()
	{
		Integer number = configManager.getRSProfileConfiguration(SkillingSlayerConfig.GROUP_NAME, SkillingSlayerConfig.TASK_KEY, int.class);
		Integer left = configManager.getRSProfileConfiguration(SkillingSlayerConfig.GROUP_NAME, SkillingSlayerConfig.AMOUNT_KEY, int.class);
		Integer start = configManager.getRSProfileConfiguration(SkillingSlayerConfig.GROUP_NAME, SkillingSlayerConfig.INIT_AMOUNT_KEY, int.class);
		target = SkillingTarget.of(number == null ? 0 : number);
		amount = target == null || left == null ? 0 : left;
		initialAmount = target == null || start == null ? 0 : start;
		loaded = true;
		npcOverlayService.rebuild();
	}

	private void save()
	{
		String group = SkillingSlayerConfig.GROUP_NAME;
		configManager.setRSProfileConfiguration(group, SkillingSlayerConfig.TASK_KEY, target == null ? 0 : target.ordinal() + 1);
		configManager.setRSProfileConfiguration(group, SkillingSlayerConfig.AMOUNT_KEY, amount);
		configManager.setRSProfileConfiguration(group, SkillingSlayerConfig.INIT_AMOUNT_KEY, initialAmount);
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		if (!loaded)
		{
			load(); // the same account logged in again: no RuneScapeProfileChanged
		}
		int pointsVarp = client.getVarpValue(POINTS_VARP);
		if (pointsVarp < 0) // its top bit: the world has sent the two
		{
			points = pointsVarp & 0x1FFFF;
			streak = pointsVarp >> 17 & 0x3FFF;
			int task = client.getVarpValue(TASK_VARP);
			belt = task >> 22 & 0xF;
			update(SkillingTarget.of(task & 0xFF | (task >> 26 & 7) << 8), task >> 8 & 0x3FFF);
		}

		if (infoTimer != null && config.statTimeout() != 0
			&& Duration.between(infoTimer, Instant.now()).compareTo(Duration.ofMinutes(config.statTimeout())) >= 0)
		{
			infoTimer = null;
			removeCounter();
		}

		boolean panel = config.showPanel() && isShown();
		carried = panel ? names(INVENTORY, EQUIPMENT) : Set.of();
		outfit = panel && names(EQUIPMENT).containsAll(OUTFIT);
		findObjects();
	}

	/** The world's task: a new one, or what is left of it. */
	private void update(@Nullable SkillingTarget now, int left)
	{
		if (now == target && left == amount)
		{
			return;
		}

		boolean changed = now != target || left > amount;
		target = now;
		amount = now == null ? 0 : left;
		if (changed)
		{
			initialAmount = amount;
			npcOverlayService.rebuild();
		}
		save();

		if (changed)
		{
			removeCounter();
		}
		if (target == null)
		{
			infoTimer = null;
			return;
		}
		show();
	}

	/** Puts the infobox and panel up, for the expiry's time from now. */
	private void show()
	{
		infoTimer = Instant.now();
		addCounter();
		if (counter != null)
		{
			counter.setCount(amount);
		}
	}

	/** Whether the full Gatherer's outfit is worn. */
	boolean hasOutfit()
	{
		return outfit;
	}

	boolean isShown()
	{
		return infoTimer != null;
	}

	/** The gem's Activate and Check, and the satchel's and capes' Check, bring the infobox back, as the enchanted gem's Slayer's. */
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		String option = event.getMenuOption();
		String item = Text.removeTags(Strings.nullToEmpty(event.getMenuTarget()));
		if (target != null && (("Activate".equals(option) || "Check".equals(option)) && item.equalsIgnoreCase("Gatherer's gem")
			|| "Check".equals(option) && (item.equalsIgnoreCase("Skilling master's satchel") || item.startsWith("Gatherer's ring"))))
		{
			show();
		}
	}

	@Subscribe
	private void onConfigChanged(ConfigChanged event)
	{
		if (!event.getGroup().equals(SkillingSlayerConfig.GROUP_NAME) || event.getProfile() != null)
		{
			return;
		}

		if (event.getKey().equals("infobox"))
		{
			if (!config.showInfobox())
			{
				removeCounter();
			}
			else if (target != null)
			{
				show();
			}
		}
		else if (event.getKey().equals("taskPanel"))
		{
			if (config.showPanel() && target != null)
			{
				show();
			}
		}
		else
		{
			npcOverlayService.rebuild();
		}
	}

	private void addCounter()
	{
		if (!config.showInfobox() || counter != null || target == null)
		{
			return;
		}

		counter = new TaskCounter(itemManager.getImage(target.getIcon()), this, amount);
		counter.setTooltip(ColorUtil.wrapWithColorTag(target.getTitle(), TITLE) + "</br>"
			+ ColorUtil.wrapWithColorTag("Pts:", Color.YELLOW) + " " + points + "</br>"
			+ ColorUtil.wrapWithColorTag("Streak:", Color.YELLOW) + " " + streak + "</br>"
			+ ColorUtil.wrapWithColorTag("Start:", Color.YELLOW) + " " + initialAmount);
		infoBoxManager.addInfoBox(counter);
	}

	private void removeCounter()
	{
		if (counter != null)
		{
			infoBoxManager.removeInfoBox(counter);
			counter = null;
		}
	}

	/** Whether one of the target's needs is carried, worn or on the toolbelt. */
	boolean has(Need need)
	{
		return target != null && has(need, target.getNeeds().indexOf(need), belt, carried);
	}

	static boolean has(Need need, int index, int belt, Set<String> carried)
	{
		return index >= 0 && (belt >> index & 1) != 0 || carried.stream().anyMatch(need::takes);
	}

	/** The names of what is in the containers (no notes). */
	private Set<String> names(int... containers)
	{
		Set<String> names = new HashSet<>();
		for (int id : containers)
		{
			ItemContainer container = client.getItemContainer(id);
			if (container == null)
			{
				continue;
			}
			for (Item item : container.getItems())
			{
				if (item != null && item.getId() >= 0 && item.getQuantity() > 0)
				{
					ItemComposition definition = itemManager.getItemComposition(item.getId());
					if (definition.getNote() == -1 && definition.getName() != null)
					{
						names.add(definition.getName());
					}
				}
			}
		}
		return names;
	}

	/** Looks the scene over for the task's objects each tick, as Object Markers: a mined rock is another object until it is back. */
	private void findObjects()
	{
		objects.clear();
		Set<Integer> ids = SkillingSpots.objects(target);
		Player local = client.getLocalPlayer();
		if (ids.isEmpty() || local == null || !config.highlightHull() && !config.highlightTile())
		{
			return;
		}
		LocalPoint here = local.getLocalLocation();
		for (TileObject object : client.getTileObjects())
		{
			if (ids.contains(object.getId()) && object.getLocalLocation().distanceTo(here) <= RANGE)
			{
				objects.add(object);
			}
		}
	}
}
