package net.runelite.client.plugins.routeplanner;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: draws the route its player asked for (/route, or a shift-click on the world map) on the ground, the minimap
 * and the world map. The world plans it (platform.agent.nav.RoutePreview) and counts each new one in a varp; the
 * tiles are read once per route from /api/route, and what is walked is dropped from the line here.
 */
@Slf4j
@PluginDescriptor(
	name = "Route Planner",
	description = "Draws the way to where you Shift-click on the world map, with the teleports and doors to take",
	tags = {"path", "route", "map", "shortest", "teleport", "walk"}
)
public class RoutePlannerPlugin extends Plugin
{
	/** RoutePreview.VARP: the count of routes drawn, 0 for none. */
	private static final int VARP = 3988;
	/** The line follows the player while they are this near it, and the route is done this near its end. */
	private static final int NEAR = 5, DONE = 2;
	/** How far past the first stretch they are near the player may have cut ahead, in tiles. */
	private static final int AHEAD = 24;

	static final class Route
	{
		int[] dest;
		/** Corners: [x, y, z, starts a new piece]. */
		List<int[]> path;
		List<Stop> stops;
		/** The route as the world sent it, and the corner of it this one starts from; null on that one itself. */
		transient Route whole;
		transient int from;
	}

	static final class Stop
	{
		int x, y, z;
		String label;
	}

	@Inject
	private Client client;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	@Inject
	private RouteSceneOverlay sceneOverlay;

	@Inject
	private RouteMapOverlay mapOverlay;

	private int seen;
	private volatile Route route;

	Route route()
	{
		return route;
	}

	@Override
	protected void startUp()
	{
		seen = 0;
		overlayManager.add(sceneOverlay);
		overlayManager.add(mapOverlay);
		rt4.AcademyWorldMap.route(() ->
		{
			Route r = route;
			return r == null ? null : r.dest;
		}, this::clear);
	}

	/** The world map's Clear route: gone at once here, and the world told. */
	private void clear()
	{
		route = null;
		rt4.AcademyWorldMap.routeOff();
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(sceneOverlay);
		overlayManager.remove(mapOverlay);
		rt4.AcademyWorldMap.route(null, null);
		route = null;
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		Player me = client.getLocalPlayer();
		WorldPoint at = me == null ? null : me.getWorldLocation();
		int now = client.getVarpValue(VARP);
		if (now != seen)
		{
			seen = now;
			route = null;
			if (now != 0 && me != null)
			{
				String name = me.getName();
				executor.execute(() -> fetch(name, now));
			}
		}
		Route r = route;
		if (r != null && at != null)
		{
			route = ahead(r, at);
		}
	}

	private void fetch(String player, int wanted)
	{
		try
		{
			HttpURLConnection c = (HttpURLConnection) new URL(rt4.GlobalJsonConfig.agentUrl() + "/api/route?player=" + URLEncoder.encode(player, "UTF-8")).openConnection();
			c.setConnectTimeout(3000);
			c.setReadTimeout(6000);
			rt4.AcademySession.sign(c); // the player's own data: the world's session key
			try (InputStreamReader in = new InputStreamReader(rt4.AcademyHttp.capped(c.getInputStream()), StandardCharsets.UTF_8))
			{
				Route r = gson.fromJson(in, Route.class);
				if (wanted == seen && r != null && r.path != null && r.dest != null && r.stops != null)
				{
					route = r;
				}
			}
		}
		catch (Exception e)
		{
			log.debug("route", e);
		}
	}

	/**
	 * [r] from the player on: the line before the stretch they stand on is dropped, and the stops passed with it. The
	 * stretch is the nearest of those still ahead, measured on the line as the world sent it ([Route.whole]), so one who
	 * cuts a corner is on the stretch past it. The route unchanged while they are off it (they may come back), null
	 * once they are there.
	 */
	static Route ahead(Route r, WorldPoint at)
	{
		if (at.getPlane() == r.dest[2] && Math.max(Math.abs(at.getX() - r.dest[0]), Math.abs(at.getY() - r.dest[1])) <= DONE)
		{
			return null;
		}
		Route whole = r.whole == null ? r : r.whole;
		int best = -1;
		double nearest = NEAR + 1, along = 0;
		boolean met = false;
		for (int i = r.from; i < whole.path.size() && !(met && along > AHEAD); i++)
		{
			int[] a = whole.path.get(i), b = i + 1 < whole.path.size() && whole.path.get(i + 1)[3] == 0 ? whole.path.get(i + 1) : a;
			double d = a[2] == at.getPlane() ? distance(a, b, at.getX(), at.getY()) : NEAR + 1;
			if (d < nearest || d == nearest && best == i - 1 && d <= NEAR)
			{
				nearest = d;
				best = i;
			}
			// from the first stretch they are near, only so far ahead: a route may pass the same place again later
			if (met)
			{
				along += Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]));
			}
			else if (d <= NEAR)
			{
				met = true;
				along = Math.max(Math.abs(b[0] - at.getX()), Math.abs(b[1] - at.getY()));
			}
		}
		if (best < 0)
		{
			return r;
		}
		Route out = new Route();
		out.whole = whole;
		out.from = best;
		out.dest = r.dest;
		out.path = new ArrayList<>(whole.path.subList(best, whole.path.size()));
		int[] first = out.path.get(0);
		boolean onLine = out.path.size() > 1 && out.path.get(1)[3] == 0;
		out.path.set(0, onLine ? new int[] {at.getX(), at.getY(), at.getPlane(), 1} : new int[] {first[0], first[1], first[2], 1});
		int pieces = 0;
		for (int[] p : whole.path.subList(0, best + 1))
		{
			pieces += p[3];
		}
		// each piece ends in a stop with no name: what comes before this piece's own is behind them
		int from = 0;
		for (int ends = 0; from < whole.stops.size(); from++)
		{
			if (whole.stops.get(from).label == null && ++ends == pieces)
			{
				break;
			}
		}
		out.stops = new ArrayList<>(whole.stops.subList(from, whole.stops.size()));
		return out;
	}

	/** How far a tile is from the stretch [a] to [b], in tiles. */
	private static double distance(int[] a, int[] b, int x, int y)
	{
		double dx = b[0] - a[0], dy = b[1] - a[1], len = dx * dx + dy * dy;
		double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (y - a[1]) * dy) / len));
		return Math.max(Math.abs(a[0] + t * dx - x), Math.abs(a[1] + t * dy - y));
	}
}
