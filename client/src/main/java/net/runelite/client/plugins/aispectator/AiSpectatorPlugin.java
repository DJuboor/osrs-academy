package net.runelite.client.plugins.aispectator;

import com.google.gson.Gson;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.HotkeyListener;

/**
 * academy: the AI Spectator, for watching your own AI play your character (a co-pilot session running or paused on
 * it; hidden otherwise). Its clicks show where they land (the game's own click cross, the target outlined, a label),
 * the route it walks is dotted on the ground and the minimap with its destination tile lit, and a panel holds the
 * status (Running, Paused, Waiting, Thinking) and time played, its newest line (the goal under the mouse), and the
 * session's stats, with Pause / Resume / Stop under the mouse. Items gained and lost float by the inventory; low
 * hitpoints flash the panel.
 *
 * The world sends what the client cannot know (the AI's intent): GET /api/copilot/spectate?player= on the agent layer
 * (platform.agent.Spectate), read as the co-pilot tab reads its panel, with the player's session key, every
 * [POLL_MS]. The buttons send the co-pilot's own commands through the game connection (::copilot pause|resume|stop).
 *
 * The hotkeys watch the next or previous character an AI plays (rt4.AcademyWatch), in the Agents panel's order.
 *
 * The Agents side panel (AiAgentsPanel, an icon on the plugin bar while the plugin is on) lists the account's agents and
 * characters on every world (GET /api/agents/mine), with Watch, Take over, Pause / Resume, Stop, Log in or Hop, Hand over
 * and Take back. The spectator's switches are this plugin's config (AiSpectatorConfig).
 */
@PluginDescriptor(
	name = "AI Spectator",
	description = "Watch your own AI play: its clicks, its path, what it says and its session's stats",
	tags = {"ai", "copilot", "co-pilot", "bot", "spectator", "path", "stats", "xp"}
)
public class AiSpectatorPlugin extends Plugin
{
	static final long POLL_MS = 600, AWAY_MS = 60_000;
	/** A click older than this when it first arrives (the client just started) is not shown. */
	static final long STALE_MS = 3000;
	static final int INVENTORY = 93;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	@Inject
	private AiSpectatorConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private AiSpectatorSceneOverlay sceneOverlay;

	@Inject
	private AiSpectatorWidgetOverlay widgetOverlay;

	@Inject
	private AiSpectatorPanelOverlay panelOverlay;

	@Inject
	private KeyManager keyManager;

	@Inject
	private ClientToolbar clientToolbar;

	// academy: the Agents side panel (its icon on the plugin bar): the account's agents on every world
	private AiAgentsPanel agentsPanel;
	private NavigationButton agentsButton;
	private ScheduledFuture<?> agentsPoller;
	/** The panel's last action's line, and when: shown over the list for a while. */
	private volatile String agentsSaid = "";
	private volatile long agentsSaidAt;
	static final long AGENTS_MS = 3000, SAID_MS = 8000;

	private ScheduledFuture<?> poller;
	private volatile String playerName;
	private volatile long retryAt;
	/** The world's last answer (null: none, or not active), and the client clock when it came. */
	private volatile AiSpectatorView view;
	private volatile long readAt;
	private volatile long lastSeq = -1;
	private volatile long lastClickT;
	/** Clicks arrived and not yet drawn: the scene overlay takes them on the client thread. */
	final ConcurrentLinkedQueue<AiSpectatorView.Action> arrived = new ConcurrentLinkedQueue<>();
	/** Item changes floating by the inventory: id, change, when (client ms). */
	final List<long[]> floaters = new CopyOnWriteArrayList<>();
	private Map<Integer, Integer> held;
	private WorldPoint lastTile;
	private volatile boolean moving;
	/** The newest said line's time, and when it was first seen here (it shows overhead for a while). */
	private long saidT = -1;
	volatile String overhead;
	volatile long overheadAt;

	private final MouseAdapter mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			String command = panelOverlay.button(e.getPoint());
			if (command != null)
			{
				e.consume(); // the game must not walk there too: a click pauses the AI
				clientThread.invokeLater(() -> rt4.Cheat.sendCheatPacket(rt4.JagString.of("::copilot " + command)));
			}
			return e;
		}
	};

	private final HotkeyListener previousAgent = new HotkeyListener(() -> config.previousAgent())
	{
		@Override
		public void hotkeyPressed()
		{
			executor.execute(() -> cycle(-1));
		}
	};
	private final HotkeyListener nextAgent = new HotkeyListener(() -> config.nextAgent())
	{
		@Override
		public void hotkeyPressed()
		{
			executor.execute(() -> cycle(1));
		}
	};

	@Override
	protected void startUp()
	{
		oldShowFeed();
		panelOverlay.setPosition(config.panelPosition());
		overlayManager.add(sceneOverlay);
		overlayManager.add(widgetOverlay);
		overlayManager.add(panelOverlay);
		mouseManager.registerMouseListener(mouse);
		keyManager.registerKeyListener(previousAgent);
		keyManager.registerKeyListener(nextAgent);
		poller = executor.scheduleWithFixedDelay(this::poll, POLL_MS, POLL_MS, TimeUnit.MILLISECONDS);
		agentsPanel = new AiAgentsPanel(agentActions);
		rt4.AcademyFleet.status = c ->
		{
			AiAgentsModel.Status s = AiAgentsModel.status(c);
			return new Object[] {s.text, AiAgentsPanel.color(s.kind).getRGB() & 0xFFFFFF};
		};
		agentsButton = NavigationButton.builder()
			.tooltip("AI Agents")
			.icon(AiAgentsPanel.icon())
			.priority(4)
			.panel(agentsPanel)
			.build();
		clientToolbar.addNavigation(agentsButton);
		agentsPoller = executor.scheduleWithFixedDelay(this::pollAgents, AGENTS_MS, AGENTS_MS, TimeUnit.MILLISECONDS);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(sceneOverlay);
		overlayManager.remove(widgetOverlay);
		overlayManager.remove(panelOverlay);
		mouseManager.unregisterMouseListener(mouse);
		keyManager.unregisterKeyListener(previousAgent);
		keyManager.unregisterKeyListener(nextAgent);
		if (poller != null)
		{
			poller.cancel(false);
		}
		if (agentsPoller != null)
		{
			agentsPoller.cancel(false);
		}
		clientToolbar.removeNavigation(agentsButton);
		rt4.AcademyFleet.status = null;
		view = null;
		lastSeq = -1;
		arrived.clear();
		floaters.clear();
		held = null;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (AiSpectatorConfig.GROUP.equals(e.getGroup()))
		{
			if ("showFeed".equals(e.getKey()) && e.getNewValue() != null)
			{
				oldShowFeed();
			}
			panelOverlay.setPosition(config.panelPosition());
			}
	}

	// ---- academy: the Agents side panel ----

	/**
	 * The account's agents on every world (rt4.AcademyAgents: the world's /api/agents/mine), every [AGENTS_MS] while the
	 * panel shows: with this login's session key in the game, else with the account's Remember-me token (the title
	 * screen, a watch).
	 */
	private void pollAgents()
	{
		AiAgentsPanel panel = agentsPanel;
		if (panel == null || !panel.isShowing())
		{
			return;
		}
		String name = playerName;
		rt4.AcademyAccounts.Account a = rt4.AcademyLogin.remembered();
		String token = a == null ? null : a.token;
		rt4.AcademyAgents.View v = agents();
		String why = v != null ? "" : token == null && name == null ? "Log in with Remember me ticked to see your agents here." : "The world didn't answer: trying again.";
		if (System.currentTimeMillis() - agentsSaidAt < SAID_MS)
		{
			why = agentsSaid;
		}
		// the row "You" is: the character this client plays, else the one the title screen logs in
		boolean inGame = name != null && client.getGameState() == GameState.LOGGED_IN && !rt4.AcademyWatch.on();
		String me = inGame ? key(name) : rt4.AcademyLogin.selected();
		int meWorld = inGame ? rt4.AcademyHop.currentWorld() : rt4.AcademyLogin.selectedWorld();
		// lit: the character on the stones, the one watched or played
		boolean on = name != null && client.getGameState() == GameState.LOGGED_IN;
		String lit = on ? key(name) : null;
		int litWorld = on ? rt4.AcademyHop.currentWorld() : 0;
		if (v != null && v != rt4.AcademyAgents.pinned)
		{
			// the watch's strip reads whose AI the watched one is, and whether it is paused, from here
			rt4.AcademyAgents.last = v;
			rt4.AcademyAgents.lastFor = v.account;
		}
		rt4.AcademyAgents.View view = v;
		String line = why;
		SwingUtilities.invokeLater(() -> panel.show(view, line, me, meWorld, inGame, lit, litWorld));
	}

	/** A button's outcome: over the panel's list, and in the chat in the game; the list read again. */
	private void agentsReport(String said)
	{
		if (said == null)
		{
			return;
		}
		agentsSaid = said;
		agentsSaidAt = System.currentTimeMillis();
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			clientThread.invokeLater(() -> rt4.AcademyRuneLite.gameMessage(said));
		}
		executor.execute(this::pollAgents);
	}

	/** Whether [c] is the character this client plays now (its co-pilot is told through the game connection). */
	private boolean playing(rt4.AcademyAgents.Char c)
	{
		String name = playerName;
		return name != null && !rt4.AcademyWatch.on() && client.getGameState() == GameState.LOGGED_IN
			&& key(name).equals(c.name) && c.worldId == rt4.AcademyHop.currentWorld();
	}

	private final AiAgentsPanel.Actions agentActions = new AiAgentsPanel.Actions()
	{
		@Override
		public void watch(rt4.AcademyAgents.Char c)
		{
			clientThread.invokeLater(() -> agentsReport(rt4.AcademyWatch.watch(c.name, c.worldId)));
		}

		@Override
		public void takeOver(rt4.AcademyAgents.Char c)
		{
			if (playing(c))
			{
				agentsReport("You're playing " + rt4.AcademyCharacters.shownName(c.name) + " already: Pause takes the controls.");
				return;
			}
			clientThread.invokeLater(() -> agentsReport(rt4.AcademyWatch.takeOver(c.name, c.worldId)));
		}

		@Override
		public void logIn(rt4.AcademyAgents.Char c)
		{
			clientThread.invokeLater(() -> agentsReport(rt4.AcademyWatch.takeOver(c.name, c.worldId)));
		}

		@Override
		public void command(rt4.AcademyAgents.Char c, String cmd)
		{
			if (c.agent == null && playing(c))
			{
				clientThread.invokeLater(() -> rt4.Cheat.sendCheatPacket(rt4.JagString.of("::copilot " + cmd)));
				agentsReport(null);
				return;
			}
			rt4.AcademyAccounts.Account a = rt4.AcademyLogin.remembered();
			String token = a == null ? null : a.token;
			String player = token != null ? rt4.AcademyAccounts.key(a.name) : playerName;
			if (player == null)
			{
				agentsReport("Log in with Remember me ticked to run your agents from here.");
				return;
			}
			String shown = rt4.AcademyCharacters.shownName(c.name);
			executor.execute(() ->
			{
				String why = rt4.AcademyAgents.command(rt4.GlobalJsonConfig.agentUrl(), player, token, cmd, c.character);
				agentsReport(why != null ? why : shown + (cmd.equals("pause") ? " is paused." : cmd.equals("resume") ? " goes on." : " is stopping."));
			});
		}

		@Override
		public void handOver(rt4.AcademyAgents.Char c, String agent)
		{
			if (playerName == null || rt4.AcademyWatch.on())
			{
				agentsReport("Log in to hand a character over.");
				return;
			}
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("character", c.character);
			body.put("agent", agent);
			executor.execute(() -> manage("/api/mcp-token/give", body, rt4.AcademyCharacters.shownName(c.name) + " is " + agent + "'s now."));
			agentsReport(null);
		}

		@Override
		public void takeBack(rt4.AcademyAgents.Char c)
		{
			if (playerName == null || rt4.AcademyWatch.on())
			{
				agentsReport("Log in to take a character back.");
				return;
			}
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("character", c.character);
			executor.execute(() -> manage("/api/mcp-token/take", body, rt4.AcademyCharacters.shownName(c.name) + " is yours again."));
		}

		@Override
		public void fleet()
		{
			if (client.getGameState() != GameState.LOGGED_IN)
			{
				agentsReport("Log in to see your characters in the Fleet view.");
				return;
			}
			clientThread.invokeLater(rt4.AcademyFleet::open);
		}

		@Override
		public void bank()
		{
			if (client.getGameState() != GameState.LOGGED_IN)
			{
				agentsReport("Log in to see your characters' banks.");
				return;
			}
			clientThread.invokeLater(rt4.AcademyFleet::openBank);
		}
	};

	/**
	 * Hand over or Take back (off the game thread): POST [body] with the player to [path], signed with the session key and
	 * this login's secret; [done], or the world's error, in the chat and over the panel's list, which is read again.
	 */
	private void manage(String path, Map<String, Object> body, String done)
	{
		String name = playerName;
		if (name == null)
		{
			return;
		}
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("player", name);
		m.putAll(body);
		String said;
		try
		{
			HttpURLConnection c = (HttpURLConnection) new URL(rt4.GlobalJsonConfig.agentUrl() + path).openConnection();
			c.setConnectTimeout(2000);
			c.setReadTimeout(5000);
			c.setRequestMethod("POST");
			rt4.AcademySession.signLogin(c); // signs with the key too
			c.setDoOutput(true);
			c.setRequestProperty("Content-Type", "application/json");
			c.getOutputStream().write(gson.toJson(m).getBytes(StandardCharsets.UTF_8));
			int code = c.getResponseCode();
			said = code == 200 ? done : error(code, code < 400 ? c.getInputStream() : c.getErrorStream());
		}
		catch (Exception e)
		{
			said = "The world didn't answer: try again.";
		}
		String line = said;
		clientThread.invokeLater(() -> rt4.AcademyRuneLite.gameMessage(line));
		agentsSaid = line; // academy: the Agents panel says it too
		agentsSaidAt = System.currentTimeMillis();
		pollAgents();
	}

	/** A refused request's line: the world's {"error"}, else its status. */
	private String error(int code, java.io.InputStream in)
	{
		try (InputStreamReader r = new InputStreamReader(rt4.AcademyHttp.capped(in), StandardCharsets.UTF_8))
		{
			Object e = gson.fromJson(r, Map.class).get("error");
			if (e instanceof String)
			{
				return (String) e;
			}
		}
		catch (Exception ignored)
		{
		}
		return "Refused (" + code + ")";
	}

	/**
	 * The account's agents on every world (the world's /api/agents/mine): with this login's session key in the game, else
	 * with the account's Remember-me token (the title screen, a watch); null when neither answers. Blocking.
	 */
	private rt4.AcademyAgents.View agents()
	{
		if (rt4.AcademyAgents.pinned != null)
		{
			return rt4.AcademyAgents.pinned;
		}
		String base = rt4.GlobalJsonConfig.agentUrl();
		String name = playerName;
		rt4.AcademyAgents.View v = null;
		if (name != null && client.getGameState() == GameState.LOGGED_IN && !rt4.AcademyWatch.on())
		{
			v = rt4.AcademyAgents.withSession(base, name);
		}
		rt4.AcademyAccounts.Account a = rt4.AcademyLogin.remembered();
		if (v == null && a != null && a.token != null)
		{
			v = rt4.AcademyAgents.withToken(base, rt4.AcademyAccounts.key(a.name), a.token);
		}
		return v;
	}

	/** A hotkey (off the game thread): watch the next (+1) or previous (-1) character an AI plays, as the panel lists them. */
	private void cycle(int dir)
	{
		String self = rt4.AcademyWatch.target() == null && playerName != null ? key(playerName) : null;
		rt4.AcademyAgents.Char next = AiAgentsModel.next(rt4.AcademyAgents.playing(agents()), rt4.AcademyWatch.target(), self, rt4.AcademyHop.currentWorld(), dir);
		if (next != null)
		{
			clientThread.invokeLater(() -> agentsReport(rt4.AcademyWatch.watch(next.name, next.worldId)));
		}
	}

	/** A player's name as the world keys it: lower case, spaces as underscores. */
	static String key(String name)
	{
		return name.trim().toLowerCase().replace(' ', '_').replace('\u00a0', '_');
	}

	/** The old Show narration switch, here or in a copy the world syncs at login (AcademySync): off is no narration lines now. */
	private void oldShowFeed()
	{
		if ("false".equals(configManager.getConfiguration(AiSpectatorConfig.GROUP, "showFeed")))
		{
			configManager.setConfiguration(AiSpectatorConfig.GROUP, "narrationLines", 0);
		}
		configManager.unsetConfiguration(AiSpectatorConfig.GROUP, "showFeed");
	}

	/** The world's view while the AI holds this character, else null: every overlay draws nothing then. */
	AiSpectatorView view()
	{
		AiSpectatorView v = view;
		return v != null && v.active && client.getGameState() == GameState.LOGGED_IN ? v : null;
	}

	/** The world's clock now, as near as the last read and this client's clock since tell it. */
	long worldNow()
	{
		AiSpectatorView v = view;
		return v == null ? System.currentTimeMillis() : v.now + (System.currentTimeMillis() - readAt);
	}

	/** The status chip's word now. */
	String status()
	{
		AiSpectatorView v = view();
		return v == null ? null : AiSpectatorView.status(v.state, v.waiting, worldNow() - lastClickT, moving || v.busy);
	}

	/** The last click that was not a walk: what the AI last did, for the danger alert. */
	AiSpectatorView.Action lastAction()
	{
		AiSpectatorView v = view();
		if (v == null || v.actions == null)
		{
			return null;
		}
		for (int i = v.actions.size() - 1; i >= 0; i--)
		{
			if (!"walk".equals(v.actions.get(i).kind))
			{
				return v.actions.get(i);
			}
		}
		return v.actions.isEmpty() ? null : v.actions.get(v.actions.size() - 1);
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		Player me = client.getLocalPlayer();
		playerName = me == null ? null : me.getName();
		WorldPoint at = me == null ? null : me.getWorldLocation();
		// walking, or at work (chopping, fighting): the status chip says Running, not Thinking
		moving = at != null && !at.equals(lastTile) || me != null && me.getAnimation() != -1;
		lastTile = at;
		AiSpectatorView v = view();
		ItemContainer inv = client.getItemContainer(INVENTORY);
		if (v == null || inv == null || !config.itemChanges())
		{
			held = null; // a fresh start when the AI next has the controls: what the player did meanwhile is theirs
			return;
		}
		Map<Integer, Integer> now = new HashMap<>();
		for (Item item : inv.getItems())
		{
			if (item != null && item.getId() > 0 && item.getQuantity() > 0)
			{
				now.merge(item.getId(), item.getQuantity(), Integer::sum);
			}
		}
		if (held != null)
		{
			long t = System.currentTimeMillis();
			AiSpectatorView.diff(held, now).forEach((id, d) -> floaters.add(new long[] {id, d, t}));
		}
		held = now;
	}

	private void poll()
	{
		String name = playerName;
		if (name == null || client.getGameState() != GameState.LOGGED_IN || System.currentTimeMillis() < retryAt)
		{
			if (client.getGameState() == GameState.LOGIN_SCREEN)
			{
				view = null;
				lastSeq = -1;
			}
			return;
		}
		try
		{
			HttpURLConnection c = (HttpURLConnection) new URL(rt4.GlobalJsonConfig.agentUrl() + "/api/copilot/spectate?player="
				+ URLEncoder.encode(name, "UTF-8")).openConnection();
			c.setConnectTimeout(2000);
			c.setReadTimeout(3000);
			rt4.AcademySession.sign(c);
			int code = c.getResponseCode();
			if (code == 429)
			{
				return; // asked too soon: the next poll asks again
			}
			if (code != 200)
			{
				view = null;
				retryAt = System.currentTimeMillis() + (code == 404 ? AWAY_MS : 5000); // a world without the route
				return;
			}
			try (InputStreamReader in = new InputStreamReader(rt4.AcademyHttp.capped(c.getInputStream()), StandardCharsets.UTF_8))
			{
				took(gson.fromJson(in, AiSpectatorView.class), System.currentTimeMillis());
			}
		}
		catch (Exception e)
		{
			view = null;
			retryAt = System.currentTimeMillis() + 5000;
		}
	}

	/** An answer read at [at] (client ms): its new clicks go to the overlays, its newest line overhead. */
	void took(AiSpectatorView v, long at)
	{
		readAt = at;
		view = v;
		if (v == null || !v.active)
		{
			return;
		}
		if (v.actions != null && !v.actions.isEmpty())
		{
			long newest = v.actions.get(v.actions.size() - 1).seq;
			boolean restarted = newest < lastSeq; // a new watch (after a relog) counts from 1 again
			for (AiSpectatorView.Action a : v.actions)
			{
				if ((a.seq > lastSeq || restarted) && v.now - a.t < STALE_MS)
				{
					arrived.add(a);
				}
				lastClickT = Math.max(lastClickT, a.t);
			}
			lastSeq = newest;
		}
		if (v.said != null && !v.said.isEmpty())
		{
			AiSpectatorView.Said s = v.said.get(v.said.size() - 1);
			if (s.t != saidT)
			{
				boolean fresh = saidT >= 0 || v.now - s.t < 10_000;
				saidT = s.t;
				if (fresh)
				{
					overhead = s.text;
					overheadAt = at;
				}
			}
		}
	}

	AiSpectatorConfig config()
	{
		return config;
	}
}
