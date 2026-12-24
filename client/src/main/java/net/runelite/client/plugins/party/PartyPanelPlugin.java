package net.runelite.client.plugins.party;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: the Group Finder group's hitpoints and prayer, as the world has them (content.system.groupfinder.PartyStatus).
 * The world counts {@link #CHANGED} up whenever what this player is told changes; each new count is one read of
 * GET /api/client/party, the player's own route, signed with the session key. No group, no reads and no panel.
 */
@PluginDescriptor(name = "Party Panel", description = "Hitpoints and prayer of everyone in your Group Finder group, wherever they are.",
	tags = {"group", "health", "hitpoints", "prayer", "party"})
public class PartyPanelPlugin extends Plugin
{
	/** PartyStatus.VARP_CHANGED on the world; 0 outside a group. */
	static final int CHANGED = 3989;
	private static final long RETRY_MS = 5000;

	/** One of the group, as the world sends it. */
	static class Member
	{
		String name;
		int hp, maxHp, prayer, maxPrayer;
		/** Where they are from this player: "here", "floor" (near, on another floor) or "away". */
		String where;
	}

	private static class Answer
	{
		List<Member> members;
	}

	@Inject private Client client;
	@Inject private OverlayManager overlays;
	@Inject private ScheduledExecutorService executor;
	@Inject private Gson gson;

	private final PartyPanelOverlay overlay = new PartyPanelOverlay(this);
	private final AtomicBoolean reading = new AtomicBoolean();
	private volatile int read;
	private volatile long retryAt;
	private volatile boolean grouped;
	private volatile List<Member> members = List.of();

	/** The test client's driver's own answer (the world's JSON) until null, for the panel's shots. */
	private static volatile List<Member> pinned;

	public static void pin(String json)
	{
		pinned = json == null ? null : parse(new Gson(), new java.io.StringReader(json));
	}

	/** Who the panel shows: nobody outside a group. */
	List<Member> members()
	{
		List<Member> given = pinned;
		return client.getGameState() != GameState.LOGGED_IN ? List.of() : given != null ? given : grouped ? members : List.of();
	}

	@Override protected void startUp()
	{
		overlays.add(overlay);
	}

	@Override protected void shutDown()
	{
		overlays.remove(overlay);
		grouped = false;
		read = 0;
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		int now = client.getVarpValue(CHANGED);
		Player me = client.getLocalPlayer();
		grouped = now != 0 && me != null;
		if (!grouped)
		{
			members = List.of();
			read = 0;
			return;
		}
		if (now == read || me.getName() == null || System.currentTimeMillis() < retryAt || !reading.compareAndSet(false, true))
		{
			return;
		}
		String name = me.getName();
		executor.execute(() -> read(name, now));
	}

	private void read(String name, int count)
	{
		try
		{
			HttpURLConnection c = (HttpURLConnection) new URL(rt4.GlobalJsonConfig.agentUrl() + "/api/client/party?player="
				+ URLEncoder.encode(name, "UTF-8")).openConnection();
			c.setConnectTimeout(3000);
			c.setReadTimeout(3000);
			rt4.AcademySession.sign(c);
			if (c.getResponseCode() != 200)
			{
				throw new java.io.IOException("party: " + c.getResponseCode());
			}
			try (InputStreamReader in = new InputStreamReader(rt4.AcademyHttp.capped(c.getInputStream()), StandardCharsets.UTF_8))
			{
				members = parse(gson, in);
				read = count;
			}
		}
		catch (Exception e)
		{
			members = List.of(); // health that is not kept up is worse than none
			retryAt = System.currentTimeMillis() + RETRY_MS;
		}
		finally
		{
			reading.set(false);
		}
	}

	static List<Member> parse(Gson gson, java.io.Reader in)
	{
		Answer a = gson.fromJson(in, Answer.class);
		return a == null || a.members == null ? List.of() : Collections.unmodifiableList(a.members);
	}
}
