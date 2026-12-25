package net.runelite.client.plugins.questhelper;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.ImageUtil;

/**
 * academy: RuneLite's Quest Helper on this world's quest guides. The steps are the world's own quest_helper answer
 * (the server: /api/quest-helper, the step guides on the wiki, worked out from the player's quest stage, items and
 * place), the same one the residents' agents read, so a guide fixed for one is fixed for both. The plugin shows it as
 * RuneLite's does: the sidebar panel, the step box, the target NPC outlined (another target's tile highlighted) with an
 * arrow, a minimap arrow, the world map's point, the step's items in the backpack, an open puzzle's next slots, and the
 * step's dialogue options in the highlight colour. Quests without a guide show their journal text.
 */
@Slf4j
@PluginDescriptor(
	name = "Quest Helper",
	description = "An in-game interactive guide for quests",
	tags = {"quest", "helper", "guide"}
)
public class QuestHelperPlugin extends Plugin
{
	private static final String SELECTED = "selectedQuest";
	private static final long POLL_MS = 1000;
	private static final int LIST_EVERY = 10; // polls between quest list reads

	@Inject
	private Client client;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private QuestHelperConfig config;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	@Inject
	private QuestHelperOverlay overlay;

	@Inject
	private QuestHelperWorldOverlay worldOverlay;

	@Inject
	private QuestHelperMinimapOverlay minimapOverlay;

	@Inject
	private QuestHelperWidgetOverlay widgetOverlay;

	@Inject
	private WorldMapPointManager worldMapPointManager;

	private QuestHelperWorldMapPoint worldMapPoint;

	private QuestHelperPanel panel;
	private NavigationButton navButton;
	private ScheduledFuture<?> poller;
	private volatile String playerName;
	private int listAge;
	/** Requests the world refused or failed in a row, the time the next may go, and the session key they went with. */
	private int refusals;
	private volatile long retryAt;
	private String sessionKey;

	/** The quest being helped with (null: none), and the world's last answer for it. */
	@Getter
	private volatile String selectedQuest;
	@Getter
	private volatile Map<String, Object> helper;
	/** The world's quest list for this player (name, state, whether a guide exists). */
	@Getter
	private volatile List<Map<String, Object>> quests = Collections.emptyList();
	/** Why the world's quest steps can't be read (null when they can). */
	@Getter
	private volatile String unreachable;

	@Override
	protected void startUp()
	{
		panel = new QuestHelperPanel(this, configManager);
		SwingUtilities.invokeLater(panel::rebuild);
		final BufferedImage icon = ImageUtil.loadImageResource(getClass(), "quest_icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Quest Helper")
			.icon(icon)
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		rt4.AcademyPhonePlugins.panel(this, new QuestHelperPhone(this, config)); // the phone has no sidebar: the panel as rows of its plugin sheet
		overlayManager.add(overlay);
		overlayManager.add(worldOverlay);
		overlayManager.add(minimapOverlay);
		overlayManager.add(widgetOverlay);
		listAge = LIST_EVERY; // due now
		poller = executor.scheduleWithFixedDelay(this::poll, POLL_MS, POLL_MS, TimeUnit.MILLISECONDS);
	}

	@Override
	protected void shutDown()
	{
		poller.cancel(false);
		overlayManager.remove(overlay);
		overlayManager.remove(worldOverlay);
		overlayManager.remove(minimapOverlay);
		overlayManager.remove(widgetOverlay);
		showOnWorldMap(null);
		clientToolbar.removeNavigation(navButton);
		rt4.AcademyChat.highlightOptions = Collections.emptyList();
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		Player me = client.getLocalPlayer();
		String name = me == null ? null : me.getName();
		if (!Objects.equals(name, playerName))
		{
			playerName = name;
			listAge = LIST_EVERY; // due now
			selectedQuest = name == null ? null : configManager.getRSProfileConfiguration(QuestHelperConfig.GROUP, SELECTED);
			helper = null;
		}
		showOnWorldMap(config.showWorldMapPoint() ? point(target()) : null);
	}

	private void showOnWorldMap(WorldPoint at)
	{
		String quest = selectedQuest == null ? "Quest Helper" : selectedQuest;
		if (worldMapPoint == null ? at == null : worldMapPoint.getWorldPoint().equals(at) && worldMapPoint.getName().equals(quest))
		{
			return;
		}
		if (worldMapPoint != null)
		{
			worldMapPointManager.remove(worldMapPoint);
			worldMapPoint = null;
		}
		if (at != null)
		{
			worldMapPoint = new QuestHelperWorldMapPoint(at, quest);
			worldMapPointManager.add(worldMapPoint);
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (QuestHelperConfig.GROUP.equals(e.getGroup()) && SELECTED.equals(e.getKey()) && Objects.equals(e.getProfile(), configManager.getRSProfileKey())
			&& !Objects.equals(e.getNewValue(), selectedQuest))
		{
			select(e.getNewValue()); // set from outside the panel (the test client's driver)
			return;
		}
		if (QuestHelperConfig.GROUP.equals(e.getGroup()))
		{
			SwingUtilities.invokeLater(panel::rebuild); // the list's filter, order or completed quests changed
		}
	}

	/** The panel chose a quest (null: back to the list). */
	void select(String quest)
	{
		selectedQuest = quest;
		helper = null;
		if (quest == null)
		{
			configManager.unsetRSProfileConfiguration(QuestHelperConfig.GROUP, SELECTED);
			rt4.AcademyChat.highlightOptions = Collections.emptyList();
		}
		else
		{
			configManager.setRSProfileConfiguration(QuestHelperConfig.GROUP, SELECTED, quest);
		}
		retryAt = 0; // asked for: try at once
		executor.execute(this::poll);
	}

	/** Once a second: the selected quest's step; the quest list now and then (and when asked). */
	@SuppressWarnings("unchecked")
	private void poll()
	{
		GameState state = client.getGameState();
		if (state == GameState.LOGIN_SCREEN)
		{
			playerName = null; // no game ticks while logged out: the name would stay, and the world refuse it every second
		}
		String name = playerName;
		if (name == null || state != GameState.LOGGED_IN)
		{
			return;
		}
		String key = rt4.AcademySession.key();
		if (!Objects.equals(key, sessionKey))
		{
			sessionKey = key; // a new login's key: ask at once
			refusals = 0;
			retryAt = 0;
		}
		long now = System.currentTimeMillis();
		if (now < retryAt)
		{
			return;
		}
		try
		{
			String quest = selectedQuest;
			if (quest != null)
			{
				Map<String, Object> answer = fetch(name, quest);
				if (Objects.equals(quest, selectedQuest) && answer != null && answer.get("error") == null)
				{
					helper = answer;
					rt4.AcademyChat.highlightColour = config.textHighlightColor().getRGB() & 0xFFFFFF;
					rt4.AcademyChat.highlightOptions = config.highlightDialogue() ? dialogue(answer) : Collections.emptyList();
					SwingUtilities.invokeLater(panel::rebuild);
				}
			}
			if (++listAge > LIST_EVERY)
			{
				listAge = 0;
				Map<String, Object> list = fetch(name, null);
				if (list != null && list.get("quests") instanceof List)
				{
					quests = (List<Map<String, Object>>) list.get("quests");
					SwingUtilities.invokeLater(panel::rebuild);
				}
			}
		}
		catch (Exception e)
		{
			if (unreachable == null)
			{
				log.warn("quest helper: {}", e.toString()); // once: a world without /api/quest-helper fails every second
				SwingUtilities.invokeLater(panel::rebuild);
			}
			unreachable = e.toString();
			retryAt = now + rt4.AcademySession.retryAfterMs(++refusals);
			return;
		}
		unreachable = null;
		refusals = 0;
	}

	void refreshList()
	{
		listAge = LIST_EVERY; // due now
		retryAt = 0;
		executor.execute(this::poll);
	}

	private Map<String, Object> fetch(String player, String quest) throws Exception
	{
		String url = rt4.GlobalJsonConfig.agentUrl() + "/api/quest-helper?player=" + URLEncoder.encode(player, "UTF-8")
			+ (quest == null ? "" : "&quest=" + URLEncoder.encode(quest, "UTF-8"));
		HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
		connection.setConnectTimeout(3000);
		connection.setReadTimeout(6000);
		rt4.AcademySession.sign(connection); // the player's own data: the world's session key
		try (InputStreamReader in = new InputStreamReader(rt4.AcademyHttp.capped(connection.getInputStream()), StandardCharsets.UTF_8))
		{
			return gson.fromJson(in, new TypeToken<Map<String, Object>>() { }.getType());
		}
	}

	/** The current step's: its leg's options when a leg is under way, else its own. */
	@SuppressWarnings("unchecked")
	private static List<String> dialogue(Map<String, Object> answer)
	{
		Map<String, Object> step = (Map<String, Object>) answer.get("step");
		if (step == null)
		{
			return Collections.emptyList();
		}
		Map<String, Object> next = (Map<String, Object>) step.get("next");
		Object d = next != null && next.get("dialogue") != null ? next.get("dialogue") : step.get("dialogue");
		List<String> out = new ArrayList<>();
		if (d instanceof List)
		{
			for (Object o : (List<Object>) d)
			{
				out.add(String.valueOf(o));
			}
		}
		return out;
	}

	/** What to walk to now: the route's next leg while one is under way, else the step's own target. */
	@SuppressWarnings("unchecked")
	Map<String, Object> target()
	{
		Map<String, Object> answer = helper;
		Map<String, Object> step = answer == null ? null : (Map<String, Object>) answer.get("step");
		if (step == null)
		{
			return null;
		}
		Map<String, Object> next = (Map<String, Object>) step.get("next");
		if (next != null && next.get("target") != null)
		{
			return (Map<String, Object>) next.get("target");
		}
		return (Map<String, Object>) step.get("target");
	}

	/**
	 * The backpack items to highlight (lower case): what the step's action uses, as Quest Helper's highlighted item
	 * requirements: the item of a use, the one it is used on, the item of an item option. The leg's action while a leg
	 * is under way.
	 */
	@SuppressWarnings("unchecked")
	java.util.Set<String> highlightItems()
	{
		Map<String, Object> answer = helper;
		Map<String, Object> step = answer == null ? null : (Map<String, Object>) answer.get("step");
		return highlightItems(step);
	}

	@SuppressWarnings("unchecked")
	static java.util.Set<String> highlightItems(Map<String, Object> step)
	{
		java.util.Set<String> out = new java.util.HashSet<>();
		if (step == null)
		{
			return out;
		}
		Map<String, Object> next = (Map<String, Object>) step.get("next");
		Object action = next != null && next.get("action") != null ? next.get("action") : step.get("action");
		if (action instanceof Map)
		{
			for (String k : new String[]{"use", "on", "item"})
			{
				Object v = ((Map<String, Object>) action).get(k);
				if (v instanceof String)
				{
					out.add(((String) v).toLowerCase());
				}
			}
		}
		return out;
	}

	/** The open puzzle whose answer the world holds (name, interface, component, next: slots to click, left), or null. */
	@SuppressWarnings("unchecked")
	Map<String, Object> puzzle()
	{
		Map<String, Object> answer = helper;
		Map<String, Object> step = answer == null ? null : (Map<String, Object>) answer.get("step");
		return step == null ? null : (Map<String, Object>) step.get("puzzle");
	}

	/** The step's safe tiles (the world sends this player's own path across a grid of stones), or none. */
	@SuppressWarnings("unchecked")
	List<WorldPoint> safeTiles()
	{
		Map<String, Object> answer = helper;
		return safeTiles(answer == null ? null : (Map<String, Object>) answer.get("step"));
	}

	@SuppressWarnings("unchecked")
	static List<WorldPoint> safeTiles(Map<String, Object> step)
	{
		List<WorldPoint> out = new ArrayList<>();
		Object tiles = step == null ? null : step.get("safe_tiles");
		if (tiles instanceof List)
		{
			for (Object o : (List<Object>) tiles)
			{
				WorldPoint p = o instanceof Map ? point((Map<String, Object>) o) : null;
				if (p != null)
				{
					out.add(p);
				}
			}
		}
		return out;
	}

	static WorldPoint point(Map<String, Object> target)
	{
		if (target == null || !(target.get("x") instanceof Number) || !(target.get("y") instanceof Number))
		{
			return null;
		}
		int z = target.get("z") instanceof Number ? ((Number) target.get("z")).intValue() : 0;
		return new WorldPoint(((Number) target.get("x")).intValue(), ((Number) target.get("y")).intValue(), z);
	}

	QuestHelperConfig config()
	{
		return config;
	}
}
