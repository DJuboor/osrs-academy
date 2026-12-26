package net.runelite.client.game;

import com.google.gson.Gson;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.GameState;
import net.runelite.api.ItemComposition;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * academy: RuneLite's ItemManager: definitions from the client's cache, Grand Exchange prices from this world's
 * /api/prices?full=1 (the server's price index and its bots' rules), read off the game thread at start, at each login and every
 * 5 minutes. An item the Grand Exchange doesn't list is 0.
 */
@Singleton
@Slf4j
public class ItemManager
{
	private static final int COINS = 995;

	/** One item's prices on this world: the guide, what the bots pay and ask (null when they don't), and high alchemy. */
	@Value
	public static class Price
	{
		int id;
		int guide;
		Integer botBuy;
		Integer botSell;
		int highAlch;
	}

	private static final class PriceList
	{
		List<Price> items;
		Map<Integer, Integer> smuggler;
		Map<Integer, Integer> dungeonTiers;
	}

	/**
	 * A wearable item on this world (the server's /api/item-stats): its worn slot, a weapon's speed in ticks (else 0), its
	 * weight and the engine's 15 bonuses (attack 0-4, defence 5-9, Summoning 10, strength 11, prayer 12, magic damage 13,
	 * ranged strength 14).
	 */
	@Value
	public static class Stats
	{
		int id;
		int slot;
		boolean twoHanded;
		int speed;
		double weight;
		int[] bonuses;

		public int bonus(int i)
		{
			return bonuses != null && i < bonuses.length ? bonuses[i] : 0;
		}
	}

	private static final class StatsList
	{
		List<Stats> items;
	}

	private final Gson gson;
	private final ClientThread clientThread;
	private final ScheduledExecutorService executor;
	private final LoginRefresh loginRefresh = new LoginRefresh();
	private volatile Map<Integer, Price> prices = Collections.emptyMap();
	/** How many times the prices have been read: a list of them made before is out of date. */
	@lombok.Getter
	private volatile int pricesRead;
	private volatile Map<Integer, Integer> smuggler = Collections.emptyMap();
	private volatile Map<Integer, Integer> dungeonTiers = Collections.emptyMap();
	private volatile Map<Integer, Stats> stats = Collections.emptyMap();

	@Inject
	private ItemManager(Gson gson, ScheduledExecutorService executor, ClientThread clientThread, EventBus eventBus)
	{
		this.gson = gson;
		this.clientThread = clientThread;
		this.executor = executor;
		executor.scheduleWithFixedDelay(this::loadPrices, 0, 5, TimeUnit.MINUTES);
		executor.execute(this::loadStats);
		eventBus.register(this);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (loginRefresh.enter(event.getGameState(), rt4.GlobalJsonConfig.agentUrl()))
		{
			executor.execute(this::loadPrices);
			executor.execute(this::loadStats);
		}
	}

	/** Region loads also return to LOGGED_IN. Only a new session or world needs both full catalogs. */
	static final class LoginRefresh
	{
		private String world;

		boolean enter(GameState state, String endpoint)
		{
			if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING || state == GameState.CONNECTION_LOST)
			{
				world = null;
			}
			if (state != GameState.LOGGED_IN || endpoint.equals(world))
			{
				return false;
			}
			world = endpoint;
			return true;
		}
	}

	/** /api/prices?full=1, the full list ({"world", "items": [{"id", "guide", "botBuy", "botSell", "highAlch"}]}) by item id. */
	public static Map<Integer, Price> parsePrices(Gson gson, Reader in)
	{
		return parsePrices(gson, gson.fromJson(in, com.google.gson.JsonElement.class));
	}

	/** The same list's "smuggler" ({"<id>": coins}): what Daemonheim's Smuggler pays for one of each item he buys. */
	public static Map<Integer, Integer> parseSmuggler(Gson gson, com.google.gson.JsonElement json)
	{
		if (json == null || !json.isJsonObject() || !json.getAsJsonObject().has("smuggler"))
		{
			return Collections.emptyMap();
		}
		return gson.fromJson(json, PriceList.class).smuggler;
	}

	/** The same list's "dungeonTiers" ({"<id>": 1 to 11}): the tier of each of Daemonheim's tiered items. */
	public static Map<Integer, Integer> parseDungeonTiers(Gson gson, com.google.gson.JsonElement json)
	{
		if (json == null || !json.isJsonObject() || !json.getAsJsonObject().has("dungeonTiers"))
		{
			return Collections.emptyMap();
		}
		return gson.fromJson(json, PriceList.class).dungeonTiers;
	}

	private static Map<Integer, Price> parsePrices(Gson gson, com.google.gson.JsonElement json)
	{
		Map<Integer, Price> out = new HashMap<>();
		if (json == null || !json.isJsonObject())
		{
			return out;
		}
		if (!json.getAsJsonObject().has("items"))
		{
			// a world from before ?full=1 answers its bare guide map ({"id": guide}): the guide, nothing else
			for (Map.Entry<String, com.google.gson.JsonElement> e : json.getAsJsonObject().entrySet())
			{
				out.put(Integer.parseInt(e.getKey()), new Price(Integer.parseInt(e.getKey()), e.getValue().getAsInt(), null, null, 0));
			}
			return out;
		}
		PriceList list = gson.fromJson(json, PriceList.class);
		if (list != null && list.items != null)
		{
			for (Price p : list.items)
			{
				out.put(p.getId(), p);
			}
		}
		return out;
	}

	private void loadPrices()
	{
		try
		{
			HttpURLConnection connection = (HttpURLConnection) new URL(rt4.GlobalJsonConfig.agentUrl() + "/api/prices?full=1").openConnection();
			connection.setConnectTimeout(5000);
			connection.setReadTimeout(10000);
			try (InputStreamReader in = new InputStreamReader(rt4.AcademyHttp.capped(connection.getInputStream()), StandardCharsets.UTF_8))
			{
				com.google.gson.JsonElement json = gson.fromJson(in, com.google.gson.JsonElement.class);
				prices = parsePrices(gson, json);
				pricesRead++;
				smuggler = parseSmuggler(gson, json);
				dungeonTiers = parseDungeonTiers(gson, json);
				log.info("{} item prices", prices.size());
			}
		}
		catch (Exception e)
		{
			log.warn("item prices not read: {}", e.toString());
		}
	}

	/** /api/item-stats ({"items": [{"id", "slot", "twoHanded", "speed", "weight", "bonuses"}]}) by item id. */
	public static Map<Integer, Stats> parseStats(Gson gson, Reader in)
	{
		Map<Integer, Stats> out = new HashMap<>();
		StatsList list = gson.fromJson(in, StatsList.class);
		if (list != null && list.items != null)
		{
			for (Stats s : list.items)
			{
				out.put(s.getId(), s);
			}
		}
		return out;
	}

	// the definitions change only with a new build of the world: read at start and at each login
	private void loadStats()
	{
		try
		{
			HttpURLConnection connection = (HttpURLConnection) new URL(rt4.GlobalJsonConfig.agentUrl() + "/api/item-stats").openConnection();
			connection.setConnectTimeout(5000);
			connection.setReadTimeout(10000);
			try (InputStreamReader in = new InputStreamReader(rt4.AcademyHttp.capped(connection.getInputStream()), StandardCharsets.UTF_8))
			{
				stats = parseStats(gson, in);
				log.info("{} item stats", stats.size());
			}
		}
		catch (Exception e)
		{
			log.warn("item stats not read: {}", e.toString());
		}
	}

	/** A wearable item's slot and bonuses on this world, or null when it isn't worn (or they aren't read yet). */
	public Stats getItemStats(int itemId)
	{
		return stats.get(itemId);
	}

	/** The Grand Exchange guide price of one of an item, 0 if it has none; coins are 1. */
	public int getItemPrice(int itemId)
	{
		if (itemId == COINS)
		{
			return 1;
		}
		Price p = prices.get(itemId);
		return p == null ? 0 : p.getGuide();
	}

	/** An item's prices on this world, or null when the Grand Exchange doesn't list it (or they aren't read yet). */
	public Price getPrice(int itemId)
	{
		return prices.get(itemId);
	}

	/** A Daemonheim item's tier, 1 to 11; 0 for one that has none. */
	public int getDungeonTier(int itemId)
	{
		return dungeonTiers.getOrDefault(itemId, 0);
	}

	/** What Daemonheim's Smuggler pays for one, in rusty coins; 0 for what he does not buy. */
	public int getSmugglerPrice(int itemId)
	{
		return smuggler.getOrDefault(itemId, 0);
	}

	/** An item's inventory picture, without its count (RuneLite's getImage(int)). */
	public AsyncBufferedImage getImage(int itemId)
	{
		return getImage(itemId, 1, false);
	}

	/** An item's inventory picture (with its count if asked); filled in on the client thread, as RuneLite's. */
	public AsyncBufferedImage getImage(int itemId, int quantity, boolean stackable)
	{
		AsyncBufferedImage image = new AsyncBufferedImage(clientThread, 36, 32, BufferedImage.TYPE_INT_ARGB);
		clientThread.invoke(() ->
		{
			if (!rt4.AcademyRuneLiteClient.drawItem(image, itemId, quantity, stackable))
			{
				return false; // again next frame, as RuneLite's does until the item's model loads
			}
			image.loaded();
			return true;
		});
		return image;
	}

	/** An item's definition; on the client thread, as the cache's are. */
	public ItemComposition getItemComposition(int itemId)
	{
		return rt4.AcademyRuneLiteClient.itemComposition(itemId);
	}

	/** An item's outline in a colour (its picture's 1px border alone), as RuneLite's; on the client thread, null in HD. */
	public BufferedImage getItemOutline(int itemId, int itemQuantity, java.awt.Color outlineColor)
	{
		java.util.List<Integer> key = java.util.List.of(itemId, itemQuantity, outlineColor.getRGB());
		BufferedImage outline = itemOutlines.getIfPresent(key);
		if (outline == null)
		{
			outline = rt4.AcademyRuneLiteClient.itemOutline(itemId, itemQuantity, outlineColor.getRGB());
			if (outline != null)
			{
				itemOutlines.put(key, outline);
			}
		}
		return outline;
	}

	private final com.google.common.cache.Cache<java.util.List<Integer>, BufferedImage> itemOutlines = com.google.common.cache.CacheBuilder.newBuilder()
		.maximumSize(128L)
		.expireAfterAccess(1, TimeUnit.HOURS)
		.build();
}
