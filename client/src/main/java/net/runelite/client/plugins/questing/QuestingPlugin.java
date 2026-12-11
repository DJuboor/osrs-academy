package net.runelite.client.plugins.questing;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * academy: the Questing world's speedrun panel (mockup d). Once a second it reads the player's run from the world
 * (GET /api/questing/run, the player's own route, signed with the session key); between reads the elapsed time goes
 * on with the client's game ticks, as the world counts its own. A world without the route (any but Questing) answers
 * 404, and is asked again only every minute.
 */
@PluginDescriptor(
	name = "Quest Speedrunning",
	description = "The run's time and splits on the Questing world",
	tags = {"questing", "speedrun", "timer", "splits"}
)
public class QuestingPlugin extends Plugin
{
	private static final long POLL_MS = 1000, AWAY_MS = 60_000, RETRY_MS = 5000;

	@Inject
	private Client client;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	@Inject
	private QuestingOverlay overlay;

	private ScheduledFuture<?> poller;
	private volatile String playerName;
	private volatile long retryAt;
	/** The world asked last (its agent layer's address). */
	private volatile String askedUrl = "";
	/** The world's view of the run (null: no run), and the client tick it was read at. */
	@Getter
	private volatile Map<String, Object> run;
	private volatile int readAt;
	private volatile int tick;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
		poller = executor.scheduleWithFixedDelay(this::poll, POLL_MS, POLL_MS, TimeUnit.MILLISECONDS);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		if (poller != null)
		{
			poller.cancel(false);
		}
		run = null;
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		tick++;
		Player me = client.getLocalPlayer();
		playerName = me == null ? null : me.getName();
	}

	/** The run's elapsed ticks now: the world's figure at the read, plus the ticks since. */
	int elapsed()
	{
		Map<String, Object> r = run;
		return r == null ? 0 : QuestingSplits.ticks(r.get("ticks")) + Math.max(0, tick - readAt);
	}

	private void poll()
	{
		String name = playerName;
		String url = rt4.GlobalJsonConfig.agentUrl();
		if (!url.equals(askedUrl))
		{
			askedUrl = url; // another world (a hop): asked at once, whatever the last one answered
			retryAt = 0;
		}
		if (name == null || client.getGameState() != GameState.LOGGED_IN || System.currentTimeMillis() < retryAt)
		{
			if (client.getGameState() == GameState.LOGIN_SCREEN)
			{
				run = null;
			}
			return;
		}
		try
		{
			HttpURLConnection c = (HttpURLConnection) new URL(url + "/api/questing/run?player="
				+ URLEncoder.encode(name, "UTF-8")).openConnection();
			c.setConnectTimeout(3000);
			c.setReadTimeout(6000);
			rt4.AcademySession.sign(c);
			int code = c.getResponseCode();
			if (code != 200)
			{
				run = null;
				// a world without the route is asked again in a minute; a refusal (the session key not here yet, just
				// after a login or a hop) soon, as the world sends the key again
				retryAt = System.currentTimeMillis() + (code == 404 ? AWAY_MS : RETRY_MS);
				return;
			}
			try (InputStreamReader in = new InputStreamReader(rt4.AcademyHttp.capped(c.getInputStream()), StandardCharsets.UTF_8))
			{
				Map<String, Object> answer = gson.fromJson(in, new TypeToken<Map<String, Object>>() { }.getType());
				run = answer != null && answer.get("quest") != null ? answer : null;
				readAt = tick;
			}
		}
		catch (Exception e)
		{
			run = null;
			retryAt = System.currentTimeMillis() + RETRY_MS;
		}
	}
}
