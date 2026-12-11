/*
 * Copyright (c) 2017, Adam <Adam@sigterm.info>
 * Copyright (c) 2018, Lotto <https://github.com/devLotto>
 * Copyright (c) 2019, gregg1494 <https://github.com/gregg1494>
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
package net.runelite.client.plugins.worldhopper;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import rt4.AcademyHop;
import rt4.AcademyHop.HopWorld;

/**
 * academy: RuneLite's World Hopper for this academy's worlds (rt4.AcademyHop): the world switcher sidebar, favourites, ping,
 * the quick-hop keys and Hop-to on the friends list. The worlds are the world list the worlds send, each asked for its
 * own player count and timed for its ping; a hop logs out, moves the client to the world and logs in again with this
 * session's login. Cut from RuneLite's: the subscription, region and world-type filters, quick-hopping out of PvP
 * worlds and the current-world ping overlay (no such worlds or regions here), ::hop, and Hop-to on clan chat members
 * (their worlds don't cross between worlds).
 */
@PluginDescriptor(
	name = "World Hopper",
	description = "Allows you to quickly hop worlds",
	tags = {"ping", "switcher"}
)
public class WorldHopperPlugin extends Plugin
{
	private static final long REFRESH_MS = 10_000; // while the sidebar shows; RuneLite pings a world every 3 s
	private static final long REFRESH_THROTTLE = 2_000;

	private static final String HOP_TO = "Hop-to";
	private static final int FRIENDS_LIST = 550; // 530's friends list interface
	private static final String CANT_LOG_OUT = "You can't log out until 10 seconds after the end of combat.";
	private static final String TELEPORTING = "Please finish your teleport before logging out.";

	@Inject
	private Client client;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private KeyManager keyManager;

	@Inject
	private WorldHopperConfig config;

	private ScheduledExecutorService executor; // its own, as RuneLite's: asking a world that's down blocks for seconds
	private NavigationButton navButton;
	private WorldSwitcherPanel panel;
	private CharactersPanel characters;
	private WorldHopperPanel hopperPanel;
	private ScheduledFuture<?> refreshFuture;
	private volatile long lastFetch;
	private int lastWorld;

	private final HotkeyListener previousKeyListener = new HotkeyListener(() -> config.previousKey())
	{
		@Override
		public void hotkeyPressed()
		{
			rt4.AcademyRuneLite.clientThreadLater(() -> hop(true));
		}
	};
	private final HotkeyListener nextKeyListener = new HotkeyListener(() -> config.nextKey())
	{
		@Override
		public void hotkeyPressed()
		{
			rt4.AcademyRuneLite.clientThreadLater(() -> hop(false));
		}
	};

	@Override
	protected void startUp()
	{
		keyManager.registerKeyListener(previousKeyListener);
		keyManager.registerKeyListener(nextKeyListener);

		panel = new WorldSwitcherPanel(this);
		characters = new CharactersPanel(this::choose, this::create, this::addExisting);
		rt4.AcademyCharacters.listener = () -> SwingUtilities.invokeLater(this::showCharacters);

		BufferedImage icon = ImageUtil.loadImageResource(WorldHopperPlugin.class, "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("World Switcher")
			.icon(icon)
			.priority(3)
			.panel(hopperPanel = new WorldHopperPanel(panel, characters, this::loadCharacters))
			.build();

		if (config.showSidebar())
		{
			clientToolbar.addNavigation(navButton);
		}

		lastWorld = AcademyHop.currentWorld();
		executor = Executors.newSingleThreadScheduledExecutor(r ->
		{
			Thread t = new Thread(r, "World Hopper");
			t.setDaemon(true);
			return t;
		});
		refreshFuture = executor.scheduleWithFixedDelay(() ->
		{
			if (AcademyHop.worlds().isEmpty() || panel.isActive())
			{
				fetch();
			}
		}, 0, REFRESH_MS, TimeUnit.MILLISECONDS);
	}

	@Override
	protected void shutDown()
	{
		refreshFuture.cancel(false);
		executor.shutdown();
		keyManager.unregisterKeyListener(previousKeyListener);
		keyManager.unregisterKeyListener(nextKeyListener);
		clientToolbar.removeNavigation(navButton);
	}

	@Subscribe
	public void onConfigChanged(final ConfigChanged event)
	{
		if (!event.getGroup().equals(WorldHopperConfig.GROUP))
		{
			return;
		}
		switch (event.getKey())
		{
			case "showSidebar":
				if (config.showSidebar())
				{
					clientToolbar.addNavigation(navButton);
				}
				else
				{
					clientToolbar.removeNavigation(navButton);
				}
				break;
			case "ping":
				SwingUtilities.invokeLater(config.ping() ? panel::showPing : panel::hidePing);
				break;
		}
	}

	private void setFavoriteConfig(int world)
	{
		configManager.setConfiguration(WorldHopperConfig.GROUP, "favorite_" + world, "true");
	}

	private boolean isFavoriteConfig(int world)
	{
		return Boolean.parseBoolean(configManager.getConfiguration(WorldHopperConfig.GROUP, "favorite_" + world));
	}

	private void clearFavoriteConfig(int world)
	{
		configManager.unsetConfiguration(WorldHopperConfig.GROUP, "favorite_" + world);
	}

	boolean isFavorite(HopWorld world)
	{
		return isFavoriteConfig(world.id);
	}

	void addToFavorites(HopWorld world)
	{
		setFavoriteConfig(world.id);
		panel.updateFavoriteMenu(world.id, true);
	}

	void removeFromFavorites(HopWorld world)
	{
		clearFavoriteConfig(world.id);
		panel.updateFavoriteMenu(world.id, false);
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (!config.menuOption() || event.getActionParam1() >>> 16 != FRIENDS_LIST || !"Message".equalsIgnoreCase(Text.removeTags(event.getOption())))
		{
			return;
		}

		// Don't add entry if user is offline, here, or on a world the hopper doesn't offer
		int world = friendWorld(Text.removeTags(event.getTarget()));
		HopWorld target = AcademyHop.find(world);
		if (world <= 0 || world == AcademyHop.currentWorld() || target == null || target.unlisted())
		{
			return;
		}

		client.createMenuEntry(-2)
			.setOption(HOP_TO)
			.setTarget(event.getTarget())
			.setType(MenuAction.RUNELITE)
			.onClick(e -> hop(world));
	}

	/** The world the friend [name] is on (the friends list's), or 0. */
	private static int friendWorld(String name)
	{
		String key = Text.standardize(name);
		for (int i = 0; i < rt4.FriendsList.size; i++)
		{
			if (rt4.FriendsList.usernames[i] != null && Text.standardize(rt4.FriendsList.usernames[i].toString()).equals(key))
			{
				return rt4.FriendsList.worlds[i];
			}
		}
		return 0;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged gameStateChanged)
	{
		if (gameStateChanged.getGameState() == GameState.LOGGED_IN && lastWorld != AcademyHop.currentWorld())
		{
			lastWorld = AcademyHop.currentWorld();
			refresh(); // the list as the new world sends it: which worlds share its accounts
		}
		if (gameStateChanged.getGameState() == GameState.LOGGED_IN)
		{
			// the character played now is the chosen one, on this world (Welcome back plays it next time)
			rt4.AcademyAccounts.Account a = account();
			String now = current();
			if (a != null && !rt4.AcademyWatch.on() && (now.equals(rt4.AcademyAccounts.key(a.name)) || mine(now))) // a watched one is not played
			{
				rt4.AcademyLogin.select(now, AcademyHop.currentWorld());
			}
			SwingUtilities.invokeLater(this::showCharacters);
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() == ChatMessageType.GAMEMESSAGE && (CANT_LOG_OUT.equals(event.getMessage()) || TELEPORTING.equals(event.getMessage())))
		{
			AcademyHop.cancel();
		}
	}

	/** Reads the worlds again (the header's "Refresh worlds", and when the sidebar opens). */
	void refresh()
	{
		if (System.currentTimeMillis() - lastFetch < REFRESH_THROTTLE)
		{
			return;
		}
		executor.execute(this::fetch);
	}

	private void fetch()
	{
		lastFetch = System.currentTimeMillis();
		AcademyHop.refresh();
		List<HopWorld> worlds = AcademyHop.worlds();
		int current = AcademyHop.currentWorld();
		SwingUtilities.invokeLater(() ->
		{
			panel.update(worlds, current);
			if (!config.ping())
			{
				panel.hidePing();
			}
		});
	}

	// ---- the Characters tab: the account's characters on every world (rt4.AcademyCharacters) ----

	/** The account this computer remembers here, with its token; null: none (the tab says how to get one). */
	private static rt4.AcademyAccounts.Account account()
	{
		rt4.AcademyAccounts.Account a = rt4.AcademyLogin.remembered();
		return a == null || a.token == null ? null : a;
	}

	/** Asks the world for the account's characters (the tab redraws when they come). On the EDT. */
	void loadCharacters()
	{
		rt4.AcademyAccounts.Account a = account();
		if (a == null)
		{
			characters.show(java.util.Collections.emptyList(), "Log in with Remember me ticked to see your account's characters here.", "");
			hopperPanel.playingAs(null);
			return;
		}
		rt4.AcademyCharacters.load(rt4.GlobalJsonConfig.agentUrl(), rt4.AcademyAccounts.key(a.name), a.token);
		showCharacters();
	}

	private void showCharacters()
	{
		rt4.AcademyAccounts.Account a = account();
		characters.account(rt4.AcademyCharacters.account.isEmpty() ? (a == null ? "" : a.name) : rt4.AcademyCharacters.account);
		String chosen = a == null ? null : rt4.AcademyLogin.selected();
		characters.show(rt4.AcademyCharacters.list, rt4.AcademyCharacters.state, chosen);
		if (hopperPanel != null)
		{
			hopperPanel.playingAs(chosen);
		}
	}

	/** The character this client plays (or last played), as the world keys it. */
	private static String current()
	{
		return rt4.Player.usernameInput == null ? "" : rt4.AcademyAccounts.key(rt4.Player.usernameInput.toString());
	}

	/** Whether [name] is one of the loaded account's characters. */
	private static boolean mine(String name)
	{
		for (rt4.AcademyCharacters.Char c : rt4.AcademyCharacters.list)
		{
			if (c.name.equals(name))
			{
				return true;
			}
		}
		return false;
	}

	/** The Characters tab's click: [c] is chosen, and the world comes next (the Worlds tab). From the EDT. */
	void choose(rt4.AcademyCharacters.Char c)
	{
		rt4.AcademyLogin.select(c.name, 0);
		showCharacters();
		hopperPanel.showWorldsTab();
	}

	/** Plays [name] on world [id]: a hop as it (this world too), or its login from the login screen. */
	private void playOn(String name, int id, String token)
	{
		rt4.AcademyLogin.select(name, id);
		rt4.AcademyRuneLite.clientThreadLater(() ->
		{
			String refused = AcademyHop.hopAs(id, name, token);
			if (refused != null && client.getGameState() == GameState.LOGGED_IN)
			{
				rt4.AcademyRuneLite.gameMessage(refused);
			}
		});
	}

	/** Adds a character made before accounts held several, with its own password, once. From the EDT. */
	void addExisting(String name, String password)
	{
		rt4.AcademyAccounts.Account a = account();
		if (a == null)
		{
			loadCharacters();
			return;
		}
		rt4.AcademyCharacters.link(rt4.GlobalJsonConfig.agentUrl(), rt4.AcademyAccounts.key(a.name), a.token, name, password, why -> { });
		showCharacters();
	}

	/** Makes a character [name] on this world (it uses the account's password) and chooses it. From the EDT. */
	void create(String name)
	{
		rt4.AcademyAccounts.Account a = account();
		rt4.AcademyCharacters.World here = world(AcademyHop.currentWorld());
		if (a == null || here == null)
		{
			loadCharacters();
			return;
		}
		rt4.AcademyCharacters.create(rt4.GlobalJsonConfig.agentUrl(), rt4.AcademyAccounts.key(a.name), a.token, here, name, made ->
			SwingUtilities.invokeLater(() -> { rt4.AcademyLogin.select(made.name, 0); loadCharacters(); }));
		showCharacters();
	}

	/** A world characters can be made on, by id; null when it is not one. */
	private static rt4.AcademyCharacters.World world(int id)
	{
		for (rt4.AcademyCharacters.World w : rt4.AcademyCharacters.worlds)
		{
			if (w.id == id)
			{
				return w;
			}
		}
		return null;
	}

	Integer getStoredPing(HopWorld world)
	{
		return config.ping() && world.ping > 0 ? world.ping : null;
	}

	/**
	 * A world chosen in the Worlds tab (on the EDT): with a character chosen it plays that character there, made there
	 * first if it has no save there (AcademyCharacters.plan); without one, the world hopper's own hop.
	 */
	void hopTo(HopWorld world)
	{
		rt4.AcademyAccounts.Account a = account();
		String chosen = a == null ? null : rt4.AcademyLogin.selected();
		boolean loaded = a != null && rt4.AcademyAccounts.key(a.name).equals(rt4.AcademyCharacters.account);
		rt4.AcademyCharacters.Plan plan = rt4.AcademyCharacters.plan(chosen, current(), AcademyHop.currentWorld(), client.getGameState() == GameState.LOGGED_IN,
			rt4.AcademyCharacters.list, world.id);
		if (plan == rt4.AcademyCharacters.Plan.MAKE_THEN_PLAY && !loaded)
		{
			plan = rt4.AcademyCharacters.Plan.PLAY; // the list is not here to say: the world makes its save at the login
		}
		switch (plan)
		{
			case NOTHING:
				rt4.AcademyRuneLite.clientThreadLater(() -> rt4.AcademyRuneLite.gameMessage("You're playing " + CharactersPanel.shown(chosen) + " on World " + world.number + " already."));
				return;
			case PLAY:
				playOn(chosen, world.id, a.token);
				return;
			case MAKE_THEN_PLAY:
				rt4.AcademyCharacters.World w = world(world.id);
				if (w == null)
				{
					playOn(chosen, world.id, a.token);
					return;
				}
				String token = a.token;
				rt4.AcademyCharacters.create(rt4.GlobalJsonConfig.agentUrl(), rt4.AcademyAccounts.key(a.name), token, w, chosen, made ->
					SwingUtilities.invokeLater(() -> playOn(chosen, world.id, token)));
				return;
			default:
				rt4.AcademyRuneLite.clientThreadLater(() -> hop(world.id));
		}
	}

	private void hop(boolean previous)
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		int world = AcademyHop.next(AcademyHop.hoppable(), AcademyHop.currentWorld(), previous);
		if (world < 0)
		{
			rt4.AcademyRuneLite.gameMessage("Couldn't find a world to quick-hop to.");
			return;
		}
		hop(world);
	}

	private void hop(int world)
	{
		String refused = AcademyHop.hop(world);
		if (refused != null)
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				rt4.AcademyRuneLite.gameMessage(refused);
			}
			return;
		}
		if (config.showWorldHopMessage() && client.getGameState() == GameState.LOGGED_IN)
		{
			rt4.AcademyRuneLite.gameMessage("Quick-hopping to World " + AcademyHop.number(world) + "..");
		}
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			lastWorld = world;
			SwingUtilities.invokeLater(() -> panel.populate(AcademyHop.worlds(), world));
		}
	}
}
