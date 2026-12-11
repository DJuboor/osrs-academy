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
package net.runelite.client.plugins.slayer;

import com.google.common.base.Strings;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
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
 * academy: RuneLite's Slayer for this world (the server's content.global.skill.slayer). The world keeps the task in
 * varp 2502 (SlayerFlags.taskFlags >> 4: the Tasks ordinal in bits 0-6, the kills left in bits 7-14) and sends it when
 * a master assigns a task, at each kill of it, and when the enchanted gem or ring of slaying tells the progress; it
 * isn't sent at login, so the task is kept in the account's profile config, as RuneLite's. Points and streak come from
 * the world's task-complete line. Targets are the NPC ids the world counts (Task), not RuneLite's names. Cut: task
 * locations (530 has none), bosses, superior foes, the !task command and RuneLite's slayer service for other plugins.
 */
@PluginDescriptor(
	name = "Slayer",
	description = "Show additional slayer task related information",
	tags = {"combat", "notifications", "overlay", "tasks"}
)
@Slf4j
public class SlayerPlugin extends Plugin
{
	static final int TASK_VARP = 2502;

	// the server's SlayerManager: "You've completed 5 tasks in a row and received 12 points, with a total of 40"
	private static final Pattern COMPLETE_POINTS = Pattern.compile("You've completed (\\d+) tasks? in a row and received \\d+ points, with a total of (\\d+)");
	private static final String COMPLETE_TASK = "You've completed your task";

	@Inject
	private Client client;

	@Inject
	private SlayerConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private SlayerOverlay overlay;

	@Inject
	private InfoBoxManager infoBoxManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private TargetWeaknessOverlay targetWeaknessOverlay;

	@Inject
	private NpcOverlayService npcOverlayService;

	@Getter(AccessLevel.PACKAGE)
	private final List<NPC> targets = new ArrayList<>();

	@Getter(AccessLevel.PACKAGE)
	private int amount;

	@Getter(AccessLevel.PACKAGE)
	private int initialAmount;

	@Getter(AccessLevel.PACKAGE)
	private String taskName;

	@Getter(AccessLevel.PACKAGE)
	@Nullable
	private Task task;

	private TaskCounter counter;
	private Instant infoTimer;

	/** academy: varp 2502 as last seen (0 until the world sends it after login). */
	private int lastVarp;

	public final Function<NPC, HighlightedNpc> isTarget = (n) ->
	{
		if ((config.highlightHull() || config.highlightTile() || config.highlightOutline()) && targets.contains(n))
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

		overlayManager.add(overlay);
		overlayManager.add(targetWeaknessOverlay);

		lastVarp = 0;
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			load();
		}
	}

	@Override
	protected void shutDown()
	{
		npcOverlayService.unregisterHighlighter(isTarget);

		overlayManager.remove(overlay);
		overlayManager.remove(targetWeaknessOverlay);
		removeCounter();
		targets.clear();
		task = null;
		taskName = null;
		amount = 0;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case HOPPING:
			case LOGIN_SCREEN:
			case CONNECTION_LOST:
				lastVarp = 0; // the world sends the varp again only at the next assignment, kill or check
				targets.clear();
				removeCounter();
				break;
		}
	}

	/** academy: the account logged in (RuneLite loads its saved task with the profile). */
	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		load();
	}

	private void load()
	{
		String name = configManager.getRSProfileConfiguration(SlayerConfig.GROUP_NAME, SlayerConfig.TASK_NAME_KEY);
		Integer amt = configManager.getRSProfileConfiguration(SlayerConfig.GROUP_NAME, SlayerConfig.AMOUNT_KEY, int.class);
		Integer init = configManager.getRSProfileConfiguration(SlayerConfig.GROUP_NAME, SlayerConfig.INIT_AMOUNT_KEY, int.class);
		if (Strings.isNullOrEmpty(name) || amt == null || amt <= 0)
		{
			setTask("", 0, 0, false);
			return;
		}
		setTask(name, amt, init == null ? 0 : init, false);
	}

	private void setProfileConfig(String key, Object value)
	{
		if (value != null)
		{
			configManager.setRSProfileConfiguration(SlayerConfig.GROUP_NAME, key, value);
		}
		else
		{
			configManager.unsetRSProfileConfiguration(SlayerConfig.GROUP_NAME, key);
		}
	}

	private void save()
	{
		setProfileConfig(SlayerConfig.AMOUNT_KEY, amount);
		setProfileConfig(SlayerConfig.INIT_AMOUNT_KEY, initialAmount);
		setProfileConfig(SlayerConfig.TASK_NAME_KEY, taskName);
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned npcSpawned)
	{
		NPC npc = npcSpawned.getNpc();
		if (isTarget(npc))
		{
			targets.add(npc);
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned npcDespawned)
	{
		NPC npc = npcDespawned.getNpc();
		targets.remove(npc);
	}

	/** academy: varp 2502, looked at each tick (no VarbitChanged here): the task and the kills left. */
	private void checkVarp()
	{
		int varp = client.getVarpValue(TASK_VARP);
		if (varp == lastVarp)
		{
			return;
		}
		lastVarp = varp;
		if (varp == 0)
		{
			return; // never sent since login (or the first task's last kill, which the chat line ends)
		}
		Task varpTask = Task.getTask(varp & 0x7F);
		updateTask(varpTask == null ? "" : varpTask.getName(), (varp >> 7) & 0xFF);
	}

	void updateTask(String name, int amount)
	{
		if (amount <= 0)
		{
			if (this.amount > 0)
			{
				log.debug("Task complete");
				setTask("", 0, 0, false);
			}
		}
		else if (!name.equalsIgnoreCase(Strings.nullToEmpty(taskName)) || amount > this.amount)
		{
			log.debug("Task change: {}x {}", amount, name);
			setTask(name, amount, amount, true);
		}
		else if (amount != this.amount)
		{
			log.debug("Amount change: {} -> {}", this.amount, amount);

			this.amount = amount;
			// save changed value
			setProfileConfig(SlayerConfig.AMOUNT_KEY, amount);

			if (config.showInfobox())
			{
				// add and update counter, set timer
				addCounter();
				if (counter != null)
				{
					counter.setCount(amount);
				}
				infoTimer = Instant.now();
			}
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		checkVarp();

		if (infoTimer != null && config.statTimeout() != 0)
		{
			Duration timeSinceInfobox = Duration.between(infoTimer, Instant.now());
			Duration statTimeout = Duration.ofMinutes(config.statTimeout());

			if (timeSinceInfobox.compareTo(statTimeout) >= 0)
			{
				removeCounter();
			}
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE) // academy: 530 has no SPAM type
		{
			return;
		}

		String msg = Text.removeTags(event.getMessage());
		Matcher m = COMPLETE_POINTS.matcher(msg);
		if (m.find())
		{
			setProfileConfig(SlayerConfig.STREAK_KEY, Integer.parseInt(m.group(1)));
			setProfileConfig(SlayerConfig.POINTS_KEY, Integer.parseInt(m.group(2)));
			updateTask("", 0);
		}
		else if (msg.startsWith(COMPLETE_TASK))
		{
			updateTask("", 0);
		}
	}

	@Subscribe
	private void onConfigChanged(ConfigChanged event)
	{
		if (!event.getGroup().equals(SlayerConfig.GROUP_NAME))
		{
			return;
		}

		if (event.getKey().equals("infobox"))
		{
			if (config.showInfobox())
			{
				addCounter();
			}
			else
			{
				removeCounter();
			}
		}
		else
		{
			npcOverlayService.rebuild();
		}
	}

	/** academy: 530's checks are the gem's Activate and the ring's Rub (RuneLite's Check on OSRS's items). */
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked menuOptionClicked)
	{
		String option = menuOptionClicked.getMenuOption();
		String target = Text.removeTags(Strings.nullToEmpty(menuOptionClicked.getMenuTarget()));
		if ("Activate".equals(option) && target.equalsIgnoreCase("Enchanted gem")
			|| "Rub".equals(option) && target.startsWith("Ring of slaying"))
		{
			log.debug("Checked slayer task");
			infoTimer = Instant.now();
			addCounter();
		}
	}

	boolean isTarget(NPC npc)
	{
		return task != null && task.isTarget(npc.getId());
	}

	private void rebuildTargetList()
	{
		targets.clear();

		for (NPC npc : client.getNpcs())
		{
			if (isTarget(npc))
			{
				targets.add(npc);
			}
		}
	}

	private void setTask(String name, int amt, int initAmt, boolean addCounter)
	{
		taskName = name;
		amount = amt;
		initialAmount = initAmt;
		task = Task.getTask(name);
		save();
		removeCounter();

		if (addCounter)
		{
			infoTimer = Instant.now();
			addCounter();
		}

		rebuildTargetList();
		npcOverlayService.rebuild();
	}

	private void addCounter()
	{
		if (!config.showInfobox() || counter != null || Strings.isNullOrEmpty(taskName) || amount <= 0)
		{
			return;
		}

		int itemSpriteId = task == null ? Task.ENCHANTED_GEM : task.getItemSpriteId();

		BufferedImage taskImg = itemManager.getImage(itemSpriteId, 1, false);
		String taskTooltip = ColorUtil.wrapWithColorTag("%s", new Color(255, 119, 0)) + "</br>";

		taskTooltip += ColorUtil.wrapWithColorTag("Pts:", Color.YELLOW)
			+ " %s</br>"
			+ ColorUtil.wrapWithColorTag("Streak:", Color.YELLOW)
			+ " %s";

		if (initialAmount > 0)
		{
			taskTooltip += "</br>"
				+ ColorUtil.wrapWithColorTag("Start:", Color.YELLOW)
				+ " " + initialAmount;
		}

		String points = configManager.getRSProfileConfiguration(SlayerConfig.GROUP_NAME, SlayerConfig.POINTS_KEY);
		String streak = configManager.getRSProfileConfiguration(SlayerConfig.GROUP_NAME, SlayerConfig.STREAK_KEY);
		counter = new TaskCounter(taskImg, this, amount);
		counter.setTooltip(String.format(taskTooltip, capsString(taskName), points == null ? "?" : points, streak == null ? "?" : streak));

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

	//Utils
	private static String capsString(String str)
	{
		return str.substring(0, 1).toUpperCase() + str.substring(1);
	}
}
