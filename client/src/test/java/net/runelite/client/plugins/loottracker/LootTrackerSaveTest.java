package net.runelite.client.plugins.loottracker;

import static org.junit.Assert.assertEquals;

import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.client.config.ConfigManager;
import net.runelite.http.api.loottracker.LootRecordType;
import org.junit.Before;
import org.junit.Test;

/** Loot reaches the settings whatever they held, and waits for its account. */
public class LootTrackerSaveTest
{
	private static final String GUARD = "loottracker.rsprofile.bean.drops_NPC_Guard";
	private final Map<String, String> kept = new HashMap<>();
	private final LootTrackerPlugin plugin = new LootTrackerPlugin();
	private final Gson gson = new com.google.gson.GsonBuilder().registerTypeAdapter(java.time.Instant.class, new com.google.gson.TypeAdapter<java.time.Instant>()
	{
		@Override
		public void write(com.google.gson.stream.JsonWriter out, java.time.Instant i) throws java.io.IOException
		{
			out.value(i == null ? null : i.toString());
		}

		@Override
		public java.time.Instant read(com.google.gson.stream.JsonReader in) throws java.io.IOException
		{
			return java.time.Instant.parse(in.nextString());
		}
	}).create();

	@Before
	public void wire() throws Exception
	{
		set("gson", gson);
		set("configManager", new ConfigManager(null, gson)
		{
			@Override
			public String getConfiguration(String group, String profile, String key)
			{
				return kept.get(getWholeKey(group, profile, key));
			}

			@Override
			public void setConfiguration(String group, String profile, String key, String value)
			{
				kept.put(getWholeKey(group, profile, key), value);
			}

			@Override
			public boolean flush()
			{
				return true;
			}
		});
	}

	private void set(String field, Object value) throws Exception
	{
		Field f = LootTrackerPlugin.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(plugin, value);
	}

	private void kill() throws Exception
	{
		plugin.addLoot("Guard", 21, LootRecordType.NPC, List.of()); // the panel is not there: the record without its drops
		Field f = LootTrackerPlugin.class.getDeclaredField("queuedLoots");
		f.setAccessible(true);
		@SuppressWarnings("unchecked")
		List<net.runelite.http.api.loottracker.LootRecord> queued = (List<net.runelite.http.api.loottracker.LootRecord>) f.get(plugin);
		queued.set(queued.size() - 1, new net.runelite.http.api.loottracker.LootRecord("Guard", LootRecordType.NPC, List.of(new net.runelite.http.api.loottracker.GameItem(995, 10)), 1));
	}

	private void submit() throws Exception
	{
		Method m = LootTrackerPlugin.class.getDeclaredMethod("submitLoot");
		m.setAccessible(true);
		m.invoke(plugin);
	}

	@Test
	public void lootBeforeTheAccountIsKnownWaitsForIt() throws Exception
	{
		kill();
		submit();
		assertTrue(kept.isEmpty());
		set("profileKey", "rsprofile.bean");
		kill();
		submit();
		assertEquals(2, gson.fromJson(kept.get(GUARD), ConfigLoot.class).kills);
	}

	@Test
	public void aRecordThatDoesNotReadIsKeptAsideAndDoesNotStopTheSave() throws Exception
	{
		set("profileKey", "rsprofile.bean");
		for (String broken : new String[]{"{\"kills\":", "null", "{\"type\":\"NPC\",\"name\":\"Guard\"}"})
		{
			kept.put(GUARD, broken);
			kill();
			submit();
			assertEquals(1, gson.fromJson(kept.get(GUARD), ConfigLoot.class).kills);
			assertEquals(broken, kept.get("loottracker.rsprofile.bean.unread_NPC_Guard"));
		}
	}

	@Test
	public void whatWasAddedInStaysNamed() throws Exception
	{
		set("profileKey", "rsprofile.bean");
		kept.put(GUARD, "{\"type\":\"NPC\",\"name\":\"Guard\",\"kills\":5,\"first\":\"2024-12-19T10:00:00Z\",\"last\":\"2024-12-20T10:00:00Z\",\"drops\":[995,2],\"from\":[\"2025-01-01T00:00:00Z\"]}");
		kill();
		submit();
		ConfigLoot l = gson.fromJson(kept.get(GUARD), ConfigLoot.class);
		assertEquals(6, l.kills);
		assertEquals(12, l.drops[1]);
		assertEquals(List.of("2025-01-01T00:00:00Z"), l.from);
	}
}
