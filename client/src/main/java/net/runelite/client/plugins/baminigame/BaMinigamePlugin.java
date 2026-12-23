/*
 * Copyright (c) 2020, BegOsrs <https://github.com/begosrs>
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
package net.runelite.client.plugins.baminigame;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemQuantityChanged;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.VarbitChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.infobox.InfoBox;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import rt4.AcademyBarbHud;
import rt4.AcademyRuneLite;
import rt4.AcademyRuneLiteClient;

/**
 * academy: BegOSRS's Ba Minigame (the plugin hub's, 1.74.0) on this world's Barbarian Assault (the server's
 * content.minigame.barbassault, with 530's screens). RuneLite's rewrites the game's widgets and reads OSRS's varbits;
 * here the role overlays (485-488) are written by AcademyBarbHud, and the wave, role, launcher eggs, score and honour
 * points come in varps the server sends (BaIds, its BATrackerVarps). What had nothing to go on is named in BaMinigameConfig.
 */
@PluginDescriptor(
	name = "BA Minigame",
	description = "Includes many features to enhance the barbarian assault minigame gameplay experience",
	tags = {"overlay", "b.a.", "barbarian assault", "minigame", "attacker", "defender", "collector", "healer"}
)
public class BaMinigamePlugin extends Plugin
{
	static final Color RED = new Color(228, 18, 31);
	static final Color DARK_GREEN = new Color(0, 153, 0);
	static final Color LIGHT_BLUE = new Color(60, 124, 240);
	static final Color LIGHT_RED = new Color(255, 35, 35);
	// also for rangers
	static final Color FIGHTER_DEATH_COLOR = new Color(255, 48, 69);
	static final Color HEALER_DEATH_COLOR = new Color(34, 150, 40);
	static final Color RUNNER_DEATH_COLOR = new Color(51, 102, 255);
	public static final Color DEFAULT_FLASH_COLOR = new Color(255, 255, 255, 126);
	private static final Color HIGHLIGHT = new Color(0xEF1020);

	private static final String CONFIG_GROUP = "baMinigame";
	private static final int BA_UNDERGROUND_REGION_ID = 10322,
		BA_TILE_START_X = 2522,
		BA_TILE_END_X = 2538,
		BA_TILE_START_Y = 3560,
		BA_TILE_END_Y = 3579;
	private static final int MAX_CORRECTIONS = 3;

	private static final Pattern ALL_DEAD = Pattern.compile("All of the Penance (Fighters|Rangers|Healers|Runners) have been killed!");
	private static final Pattern WAVE_COMPLETE = Pattern.compile("Wave \\d+ complete! You gain .*");
	private static final String QUEEN_KILLED = "Congratulations! You have killed the Penance Queen.";
	private static final String CALLS_CHANGED = "The Penance have changed their weaknesses.";
	private static final String WRONG_POISON = "That's the wrong type of poisoned food to use!";
	private static final Pattern TEAM_ROLE = Pattern.compile(".*\\((Attacker|Defender|Collector|Healer)\\)");

	/** The plugin while it is on: Ground Items leaves it what it marks (drawsGroundItem). */
	private static volatile BaMinigamePlugin running;

	@Inject
	private Client client;
	@Inject
	private ClientThread clientThread;
	@Inject
	private BaMinigameConfig config; // academy: RuneLite @Provides it; found by its field
	@Inject
	private OverlayManager overlayManager;
	@Inject
	private ItemManager itemManager;
	@Inject
	private InfoBoxManager infoBoxManager;
	@Inject
	private KeyManager keyManager;
	@Inject
	private MenuEntrySwapper menuEntrySwapper;
	@Inject
	private WaveInfoOverlay waveInfoOverlay;
	@Inject
	private CallFlashOverlay callFlashOverlay;
	@Inject
	private AttackStyleOverlay attackStyleOverlay;
	@Inject
	private InventoryOverlay inventoryOverlay;
	@Inject
	private GroundItemsOverlay groundItemsOverlay;
	@Inject
	private HoppersOverlay hoppersOverlay;
	@Inject
	private TeamHealthBarOverlay teamHealthBarOverlay;
	@Inject
	private RolePointsOverlay rolePointsOverlay;
	@Inject
	private BrokenTrapsOverlay brokenTrapsOverlay;
	@Inject
	private RoleNamesOverlay roleNamesOverlay;

	@Getter(AccessLevel.PACKAGE)
	private final List<TileObject> hoppers = new ArrayList<>();
	@Getter(AccessLevel.PACKAGE)
	private final List<TileObject> brokenTraps = new ArrayList<>();
	@Getter(AccessLevel.PACKAGE)
	private final Map<GroundItem.Key, GroundItem> groundItems = new LinkedHashMap<>();
	private final List<DeathTimeInfoBox> deathTimesInfoBoxes = new ArrayList<>();
	private final Map<Role, RolePointsInfoBox> rolePointsInfoBoxes = new EnumMap<>(Role.class);
	private Role[] playerRoles = new Role[5];
	@Getter(AccessLevel.PACKAGE)
	private Timer timer;
	private Session session;
	@Getter(AccessLevel.PACKAGE)
	private Round round;
	@Getter(AccessLevel.PACKAGE)
	private Wave wave;
	@Getter(AccessLevel.PACKAGE)
	private String lastListen = "";
	@Getter(AccessLevel.PACKAGE)
	private Instant callChanged;
	private boolean teammatesHealthHotkeyPressed;
	private Instant lastWaveCompleted = Instant.EPOCH;
	private int correctedCallCount;

	private final HotkeyListener hotkeyListener = new HotkeyListener(() -> config.healerTeammatesHealthHotkey())
	{
		@Override
		public void hotkeyPressed()
		{
			teammatesHealthHotkeyPressed = true;
		}

		@Override
		public void hotkeyReleased()
		{
			teammatesHealthHotkeyPressed = false;
		}
	};

	private Overlay[] overlays()
	{
		return new Overlay[]{waveInfoOverlay, callFlashOverlay, attackStyleOverlay, inventoryOverlay, groundItemsOverlay, hoppersOverlay,
			teamHealthBarOverlay, rolePointsOverlay, brokenTrapsOverlay, roleNamesOverlay};
	}

	@Override
	protected void startUp() throws Exception
	{
		for (Overlay overlay : overlays())
		{
			overlayManager.add(overlay);
		}
		keyManager.registerKeyListener(hotkeyListener);
		running = this;
		clientThread.invokeLater(() -> updateWave(Instant.now())); // turned on in a wave
	}

	@Override
	protected void shutDown() throws Exception
	{
		running = null;
		for (Overlay overlay : overlays())
		{
			overlayManager.remove(overlay);
		}
		keyManager.unregisterKeyListener(hotkeyListener);
		teammatesHealthHotkeyPressed = false;
		stopWave();
		groundItems.clear();
		rolePointsInfoBoxes.values().forEach(infoBoxManager::removeInfoBox);
		rolePointsInfoBoxes.clear();
		timer = null;
		round = null;
		session = null;
		clientThread.invokeLater(AcademyBarbHud::restore);
	}

	// ---- the wave ---------------------------------------------------------------------------------------------------

	private int state()
	{
		return AcademyRuneLiteClient.serverVarp(BaIds.STATE);
	}

	Role getRole()
	{
		return wave == null ? null : wave.getRole();
	}

	/** The role of a player in the wave's team, null for anyone else. */
	Role getRole(Player player)
	{
		Role role = null;
		for (int i = 0; wave != null && role == null && i < BaIds.TEAM_ROLES_VARPS; i++)
		{
			role = BaIds.teamRole(AcademyRuneLiteClient.serverVarp(BaIds.TEAM_ROLES + i), player.getId());
		}
		return role;
	}

	int getLauncherEggs(CollectorEgg egg)
	{
		return BaIds.launcherEggs(state(), egg.getSlot());
	}

	int getEggs()
	{
		return Math.max(0, BaIds.eggs(AcademyRuneLiteClient.serverVarp(BaIds.SCORE)));
	}

	int getHpHealed()
	{
		return BaIds.hpHealed(AcademyRuneLiteClient.serverVarp(BaIds.SCORE));
	}

	/** Whether the Penance the role is there for are all dead. */
	boolean isRoleComplete()
	{
		return isRoleComplete(getRole(), state());
	}

	static boolean isRoleComplete(Role role, int state)
	{
		return (role == Role.ATTACKER || role == Role.COLLECTOR) && BaIds.allDead(state, 0) && BaIds.allDead(state, 1)
			|| role == Role.HEALER && BaIds.allDead(state, 2)
			|| role == Role.DEFENDER && BaIds.allDead(state, 3);
	}

	int getLastListenItemId()
	{
		return getRole() == null ? -1 : getRole().getListenItemId(lastListen);
	}

	/** The server's wave has begun, changed or ended. */
	private void updateWave(Instant now)
	{
		final int number = BaIds.wave(state());
		if (wave != null && (number != wave.getNumber() || BaIds.role(state()) != wave.getRole()))
		{
			announceWaveTime(now); // lost or left: a won wave is done with at its message
			stopWave();
		}
		if (wave == null && number > 0)
		{
			startWave(number, BaIds.role(state()), now);
		}
	}

	private void startWave(int number, Role role, Instant now)
	{
		if (round == null || number == Round.STARTING_WAVE || number != round.getNextWave())
		{
			timer = new Timer(now);
			round = new Round(number, timer);
		}
		timer.setWaveStartTime(now);
		wave = new Wave(number, role, playerRoles);
		playerRoles = new Role[playerRoles.length];
		correctedCallCount = 0;
		callChanged = now;
		lastListen = "";
	}

	private void stopWave()
	{
		wave = null;
		lastListen = "";
		callChanged = null;
		hoppers.clear();
		brokenTraps.clear();
		deathTimesInfoBoxes.forEach(infoBoxManager::removeInfoBox);
		deathTimesInfoBoxes.clear();
	}

	/** The wave is won: its points are in the varps, its counts on the post-wave screen (the queen's has none). */
	private void onWaveWon(Instant now)
	{
		if (wave == null)
		{
			return;
		}
		announceWaveTime(now);

		final boolean colorful = config.enableGameChatColors();
		final boolean queen = wave.getNumber() == Round.ENDING_WAVE;
		for (Role role : Role.values())
		{
			wave.getRolesPoints()[role.ordinal()] = BaIds.gained(AcademyRuneLiteClient.serverVarp(BaIds.GAINED), role);
		}
		if (!queen)
		{
			final int[] counts = {BaIds.WRONG_ATTACKS, BaIds.RUNNERS_PASSED, BaIds.EGGS, BaIds.HP_HEALED, BaIds.WRONG_POISON};
			for (int i = 0; i < counts.length; i++)
			{
				wave.getAmounts()[i] = parse(AcademyRuneLiteClient.componentText(BaIds.REWARD << 16 | counts[i]));
				wave.getPoints()[i] = BaIds.breakdown(AcademyRuneLiteClient.serverVarp(BaIds.BREAKDOWN), i);
			}
			final PointsMode pointsMode = config.showRewardPointsMode();
			if (pointsMode == PointsMode.WAVE || pointsMode == PointsMode.WAVE_ROUND)
			{
				announce(Wave.pointsMessage(wave.getRolesPoints(), colorful));
			}
			final RewardsBreakdownMode breakdownMode = config.showRewardsBreakdownMode();
			if (breakdownMode == RewardsBreakdownMode.WAVE || breakdownMode == RewardsBreakdownMode.WAVE_ROUND)
			{
				announce(Wave.summaryMessage(wave.getAmounts(), wave.getPoints(), colorful));
			}
		}

		round.addWave(wave, config.rolePointsTrackingMode());
		if (session == null)
		{
			session = new Session();
		}
		session.addWave(wave, config.rolePointsTrackingMode());
		lastWaveCompleted = now;
		if (queen)
		{
			onRoundWon(now, colorful);
		}
		stopWave();
	}

	private void onRoundWon(Instant now, boolean colorful)
	{
		final DurationMode durationMode = config.showDurationMode();
		if (durationMode == DurationMode.ROUND || durationMode == DurationMode.WAVE_ROUND)
		{
			final int from = round.getStartingWave();
			announceTime(from == Round.STARTING_WAVE ? "Round duration: " : "Round duration from wave " + from + ": ",
				timer.getRoundTimeFormatted(now, config.timeUnits()));
		}
		if (round.isComplete())
		{
			final PointsMode pointsMode = config.showRewardPointsMode();
			if (pointsMode == PointsMode.ROUND || pointsMode == PointsMode.WAVE_ROUND)
			{
				announce(round.getRoundPointsMessage(colorful));
			}
			final RewardsBreakdownMode breakdownMode = config.showRewardsBreakdownMode();
			if (breakdownMode == RewardsBreakdownMode.ROUND || breakdownMode == RewardsBreakdownMode.WAVE_ROUND)
			{
				announce(round.getRoundSummaryMessage(colorful));
			}
		}
	}

	private static int parse(String number)
	{
		try
		{
			return Integer.parseInt(number.trim());
		}
		catch (NumberFormatException | NullPointerException e)
		{
			return 0;
		}
	}

	// ---- events -----------------------------------------------------------------------------------------------------

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (event.getVarpId() == BaIds.STATE)
		{
			updateWave(Instant.now());
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			stopWave();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		final Instant now = Instant.now();
		if (timer != null)
		{
			timer.onGameTick();
		}

		if (wave != null)
		{
			updateListen(getRole().getListenText());
			hoppers.clear();
			brokenTraps.clear();
			for (TileObject object : client.getTileObjects())
			{
				if (object.getId() >= BaIds.HOPPER_FIRST && object.getId() <= BaIds.HOPPER_LAST)
				{
					hoppers.add(object);
				}
				else if (object.getId() == BaIds.BROKEN_TRAP)
				{
					brokenTraps.add(object);
				}
			}
		}
		else if (client.getComponentBounds(BaIds.TEAM << 16 | BaIds.TEAM_ROW) != null)
		{
			for (int i = 0; i < playerRoles.length; i++)
			{
				playerRoles[i] = getTeamRole(AcademyRuneLiteClient.componentText(BaIds.TEAM << 16 | BaIds.TEAM_ROW + i));
			}
		}

		if (session != null && now.isAfter(lastWaveCompleted.plus(Duration.ofMinutes(config.sessionResetTime()))))
		{
			session = null;
		}
		updateRolePointsInfoBoxes();
	}

	/** The role in a row of the lobby's team overlay, "Name (Attacker)". */
	static Role getTeamRole(String row)
	{
		final Matcher matcher = TEAM_ROLE.matcher(row == null ? "" : row);
		return matcher.matches() ? Role.valueOf(matcher.group(1).toUpperCase(Locale.ROOT)) : null;
	}

	private void updateListen(String listen)
	{
		if (listen.isEmpty())
		{
			correctedCallCount = 0;
		}
		else if (!lastListen.isEmpty() && !listen.equals(lastListen)
			// Limit spam in the case your teammate decides to play with their horn :-)
			&& ++correctedCallCount <= MAX_CORRECTIONS && config.announceCallCorrection())
		{
			announce("Call correction: " + (config.enableGameChatColors() ? ColorUtil.wrapWithColorTag(listen, HIGHLIGHT) : listen));
		}
		lastListen = listen;
	}

	@Subscribe
	public void onChatMessage(ChatMessage chatMessage)
	{
		if (chatMessage.getType() != ChatMessageType.GAMEMESSAGE || wave == null)
		{
			return;
		}

		final Instant now = Instant.now();
		final String message = Text.removeTags(chatMessage.getMessage());
		final Matcher allDead = ALL_DEAD.matcher(message);
		if (message.startsWith(CALLS_CHANGED))
		{
			timer.setCallTime(now);
			callChanged = now;
			lastListen = ""; // a teammate may call again in this very tick: a new call, not a correction
			correctedCallCount = 0;
		}
		else if (message.startsWith(WRONG_POISON))
		{
			if (config.highlightNotification())
			{
				AcademyRuneLite.replaceMessage(chatMessage.getMessage(), ColorUtil.wrapWithColorTag(message, config.highlightNotificationColor()));
			}
		}
		else if (WAVE_COMPLETE.matcher(message).matches() || message.startsWith(QUEEN_KILLED))
		{
			onWaveWon(now);
		}
		else if (allDead.matches())
		{
			onAllDead(chatMessage.getMessage(), allDead.group(1), now);
		}
	}

	private void onAllDead(String message, String npc, Instant now)
	{
		final TimeUnits units = config.timeUnits();
		final float time = timer.getWaveTime(now, units);
		final DeathTimeInfoBox infoBox = new DeathTimeInfoBox(ImageUtil.loadImageResource(getClass(),
			"penance_" + npc.toLowerCase(Locale.ROOT).replaceAll("s$", "") + ".png"), this, time, units.getFormatString());
		deathTimesInfoBoxes.add(infoBox);

		final DeathTimesMode mode = config.deathTimesMode();
		if (mode == DeathTimesMode.INFO_BOX || mode == DeathTimesMode.INFOBOX_CHAT)
		{
			infoBoxManager.addInfoBox(infoBox);
		}

		final Color color = config.deathMessageColor() != null ? config.deathMessageColor() : getDeathColor(npc);
		String text = message;
		if (config.deathMessageColor() != null && isRolesOwn(getRole(), npc))
		{
			text = ColorUtil.wrapWithColorTag(text, color);
		}
		if (mode == DeathTimesMode.CHAT || mode == DeathTimesMode.INFOBOX_CHAT)
		{
			final String elapsed = String.format(units.getFormatString(), time) + "s";
			text += " " + (config.enableGameChatColors() ? ColorUtil.wrapWithColorTag(elapsed, color) : elapsed);
		}
		AcademyRuneLite.replaceMessage(message, text);
	}

	static Color getDeathColor(String npc)
	{
		return npc.equals("Healers") ? HEALER_DEATH_COLOR : npc.equals("Runners") ? RUNNER_DEATH_COLOR : FIGHTER_DEATH_COLOR;
	}

	static boolean isRolesOwn(Role role, String npc)
	{
		return role == Role.ATTACKER && (npc.equals("Fighters") || npc.equals("Rangers"))
			|| role == Role.HEALER && npc.equals("Healers")
			|| role == Role.DEFENDER && npc.equals("Runners");
	}

	@Subscribe
	public void onClientTick(ClientTick clientTick)
	{
		// The menu is not rebuilt when it is open, so don't swap or else it will repeatedly swap entries
		if (client.isMenuOpen())
		{
			return;
		}
		menuEntrySwapper.performSwaps();

		final MenuHighlightMode mode = config.menuHighlightMode();
		if (getRole() != Role.COLLECTOR || mode == MenuHighlightMode.DISABLED)
		{
			return;
		}
		for (MenuEntry entry : client.getMenuEntries())
		{
			final String target = Text.removeTags(entry.getTarget());
			if (entry.getOption().equals("Take") && isCalledEgg(target, lastListen))
			{
				final Color color = getEggColor(getLastListenItemId());
				if (mode != MenuHighlightMode.NAME)
				{
					entry.setOption(ColorUtil.prependColorTag("Take", color));
				}
				if (mode != MenuHighlightMode.OPTION)
				{
					entry.setTarget(ColorUtil.prependColorTag(target, color));
				}
			}
		}
	}

	/** "Red egg" (or a stack's "Red egg x 2") when "Red eggs" were called. */
	static boolean isCalledEgg(String target, String listen)
	{
		return listen.endsWith(" eggs") && target.startsWith(listen.substring(0, listen.length() - 1));
	}

	static Color getEggColor(int itemId)
	{
		switch (itemId)
		{
			case BaIds.GREEN_EGG:
				return Color.GREEN;
			case BaIds.RED_EGG:
				return LIGHT_RED;
			case BaIds.BLUE_EGG:
				return LIGHT_BLUE;
			default:
				return Color.YELLOW;
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!CONFIG_GROUP.equals(event.getGroup()))
		{
			return;
		}
		if ("resetPoints".equals(event.getKey()))
		{
			if (round != null)
			{
				round.resetRolePoints();
			}
			session = null;
		}
		else if ("deathTimesMode".equals(event.getKey()))
		{
			final DeathTimesMode mode = config.deathTimesMode();
			deathTimesInfoBoxes.forEach(infoBoxManager::removeInfoBox);
			if (mode == DeathTimesMode.INFO_BOX || mode == DeathTimesMode.INFOBOX_CHAT)
			{
				deathTimesInfoBoxes.forEach(infoBoxManager::addInfoBox);
			}
		}
	}

	// ---- items on the ground ----------------------------------------------------------------------------------------

	private static boolean isGameItem(int itemId)
	{
		return itemId >= BaIds.CRACKERS && itemId <= BaIds.WORMS || itemId >= BaIds.GREEN_EGG && itemId <= BaIds.YELLOW_EGG
			|| itemId == BaIds.LOGS || itemId == BaIds.HAMMER;
	}

	/**
	 * Whether the Ground Items plugin should leave an item to this one. RuneLite's plugin rewrites Ground Items' lists
	 * for as long as it is on; here they are the player's own, and only a wave's items are left out, only in a wave.
	 */
	public static boolean drawsGroundItem(int itemId, WorldPoint location)
	{
		final BaMinigamePlugin plugin = running;
		return plugin != null && plugin.wave != null && plugin.config.showGroundItemHighlights()
			&& plugin.groundItems.containsKey(new GroundItem.Key(itemId, location));
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned event)
	{
		changeGroundItem(event.getItem(), event.getTile(), event.getItem().getQuantity());
	}

	@Subscribe
	public void onItemQuantityChanged(ItemQuantityChanged event)
	{
		changeGroundItem(event.getItem(), event.getTile(), event.getNewQuantity() - event.getOldQuantity());
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned event)
	{
		changeGroundItem(event.getItem(), event.getTile(), -event.getItem().getQuantity());
	}

	private void changeGroundItem(TileItem item, Tile tile, int change)
	{
		if (!isGameItem(item.getId()))
		{
			return;
		}
		final GroundItem.Key key = new GroundItem.Key(item.getId(), tile.getWorldLocation());
		GroundItem groundItem = groundItems.get(key);
		if (groundItem == null)
		{
			if (change <= 0)
			{
				return;
			}
			groundItem = new GroundItem(item.getId(), itemManager.getItemComposition(item.getId()).getName(), tile.getWorldLocation(), 0);
			groundItems.put(key, groundItem);
		}
		groundItem.setQuantity(groundItem.getQuantity() + change);
		if (groundItem.getQuantity() <= 0)
		{
			groundItems.remove(key);
		}
	}

	// ---- role points ------------------------------------------------------------------------------------------------

	int getRolePoints(Role role)
	{
		switch (config.pointsCounterMode())
		{
			case ROUND_POINTS:
				return round == null ? 0 : round.getRolePoints(role);
			case SESSION_POINTS:
				return session == null ? 0 : session.getRolePoints(role);
			default:
				return BaIds.points(AcademyRuneLiteClient.serverVarp(BaIds.POINTS), AcademyRuneLiteClient.serverVarp(BaIds.POINTS + 1), role);
		}
	}

	/** One tracked role is shown alone. */
	static boolean isRoleDisplayed(RolePointsTrackingMode mode, Role role)
	{
		return mode.ordinal() < RolePointsTrackingMode.ATTACKER.ordinal() || mode.name().equals(role.name());
	}

	private void updateRolePointsInfoBoxes()
	{
		final boolean shown = config.displayPointsMode() == DisplayPointsMode.INFO_BOX && shouldDisplayRolePoints();
		for (Role role : Role.values())
		{
			RolePointsInfoBox infoBox = rolePointsInfoBoxes.get(role);
			if (!shown || !isRoleDisplayed(config.rolePointsTrackingMode(), role))
			{
				if (infoBox != null)
				{
					infoBoxManager.removeInfoBox(infoBox);
					rolePointsInfoBoxes.remove(role);
				}
				continue;
			}
			if (infoBox == null)
			{
				final BufferedImage image = ImageUtil.loadImageResource(getClass(), role.name().toLowerCase(Locale.ROOT) + ".png");
				infoBox = new RolePointsInfoBox(image, this, 0);
				rolePointsInfoBoxes.put(role, infoBox);
				infoBoxManager.addInfoBox(infoBox);
			}
			infoBox.setPoints(getRolePoints(role));
		}
	}

	boolean shouldDisplayRolePoints()
	{
		final DisplayPointsLocationMode mode = config.displayPointsLocationMode();
		final Player player = client.getLocalPlayer();
		return mode == DisplayPointsLocationMode.ALWAYS
			|| mode == DisplayPointsLocationMode.OUTPOST_INGAME && wave != null
			|| mode != DisplayPointsLocationMode.NEVER && player != null && isAtOutpost(player.getWorldLocation());
	}

	/** The outpost by Captain Cain and Commander Connad, and the lobby under it. */
	static boolean isAtOutpost(WorldPoint point)
	{
		return point.getRegionID() == BA_UNDERGROUND_REGION_ID
			|| point.getX() >= BA_TILE_START_X && point.getX() <= BA_TILE_END_X && point.getY() >= BA_TILE_START_Y && point.getY() <= BA_TILE_END_Y;
	}

	boolean isDisplayingHealerTeammatesHealth()
	{
		return !config.hideHealerTeammatesHealth() || teammatesHealthHotkeyPressed;
	}

	// ---- chat -------------------------------------------------------------------------------------------------------

	private void announceWaveTime(Instant now)
	{
		final DurationMode durationMode = config.showDurationMode();
		if (durationMode == DurationMode.WAVE || durationMode == DurationMode.WAVE_ROUND)
		{
			announceTime("Wave " + wave.getNumber() + " duration: ", timer.getWaveTimeFormatted(now, config.timeUnits()));
		}
	}

	private void announceTime(String preText, String time)
	{
		announce(preText + (config.enableGameChatColors() ? ColorUtil.wrapWithColorTag(time, HIGHLIGHT) : time));
	}

	/** A line of the plugin's own, after the one being added (onChatMessage runs inside Chat.add). */
	private void announce(String message)
	{
		clientThread.invokeLater(() -> AcademyRuneLite.gameMessage(message));
	}
}
