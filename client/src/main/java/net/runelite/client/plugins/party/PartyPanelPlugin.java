package net.runelite.client.plugins.party;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.ArrowMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;

/**
 * academy: the Group Finder group's hitpoints and prayer, as the world has them (content.system.groupfinder.PartyStatus).
 * The world counts {@link #CHANGED} up whenever what this player is told changes; each new count is one read of
 * GET /api/client/party, the player's own route, signed with the session key. No group, no reads and no panel. The
 * answer also has where each member is, for the world map, which is read again every few seconds while the map shows.
 */
@PluginDescriptor(name = "Party Panel", description = "Hitpoints and prayer of everyone in your Group Finder group, wherever they are, and where they are on the world map.",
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
		/** Their tile; null from a world that does not send it. */
		Integer x, y, z;

		WorldPoint at()
		{
			return x == null || y == null || z == null ? null : new WorldPoint(x, y, z);
		}
	}

	private static class Answer
	{
		List<Member> members;
	}

	@Inject private Client client;
	@Inject private OverlayManager overlays;
	@Inject private ScheduledExecutorService executor;
	@Inject private Gson gson;

	@Inject private PartyPlaces places;
	@Inject private WorldMapPointManager worldMapPointManager;

	/** While the world map shows, the group's places are read this often. */
	private static final long PLACES_MS = 3000;
	private volatile long placesAt;
	private final Map<String, ArrowMapPoint> onMap = new HashMap<>();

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
		showOnWorldMap(List.of(), null);
		grouped = false;
		read = 0;
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (pinned != null)
		{
			showOnWorldMap(pinned, null);
			return;
		}
		int now = client.getVarpValue(CHANGED);
		Player me = client.getLocalPlayer();
		grouped = now != 0 && me != null;
		if (!grouped)
		{
			members = List.of();
			read = 0;
			showOnWorldMap(List.of(), null);
			return;
		}
		boolean map = rt4.WorldMap.academyViewArea() != null;
		showOnWorldMap(members, me.getName());
		boolean stale = map && System.currentTimeMillis() - placesAt >= PLACES_MS || places.due();
		if (now == read && !stale || me.getName() == null || System.currentTimeMillis() < retryAt || !reading.compareAndSet(false, true))
		{
			return;
		}
		String name = me.getName();
		executor.execute(() -> read(name, now));
	}

	/** Everyone else in the group on the world map: a pin with their first letter, their name in its tooltip. */
	private void showOnWorldMap(List<Member> group, String me)
	{
		Map<String, WorldPoint> now = new HashMap<>();
		for (Member m : group)
		{
			if (m.name != null && !m.name.isEmpty() && !m.name.equalsIgnoreCase(me) && m.at() != null)
			{
				now.put(m.name, m.at());
			}
		}
		onMap.entrySet().removeIf(e ->
		{
			if (now.containsKey(e.getKey()))
			{
				return false;
			}
			worldMapPointManager.remove(e.getValue());
			return true;
		});
		now.forEach((name, at) ->
		{
			ArrowMapPoint p = onMap.get(name);
			if (p == null)
			{
				p = new ArrowMapPoint(at, name, ArrowMapPoint.letter(name.substring(0, 1), PartyMarkersPlugin.PARTY), null);
				onMap.put(name, p);
				worldMapPointManager.add(p);
			}
			p.setWorldPoint(at);
		});
	}

	private void read(String name, int count)
	{
		long sent = System.nanoTime();
		placesAt = System.currentTimeMillis();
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
				places.told(members, sent);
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
