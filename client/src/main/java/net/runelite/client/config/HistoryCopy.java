package net.runelite.client.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;
import java.util.TreeMap;

/**
 * academy: one character's history as the world keeps it (rt4.AcademyHistory): the plugins' keys under that account, without its name (a
 * renamed character takes its history along), and of Bank Memory's lists, which hold every account's of this computer, its own banks only.
 */
final class HistoryCopy
{
	private static final String ANY = "rsprofile.*", BANKS = "bankMemory.";

	/** [all] settings' part that is [profile]'s ("rsprofile.name"), as the copy has it; [banks]: Bank Memory's too. */
	static Map<String, String> of(Map<String, String> all, String profile, boolean banks)
	{
		Map<String, String> copy = new TreeMap<>();
		String in = "." + profile + ".";
		all.forEach((k, v) ->
		{
			if (k.contains(in))
			{
				copy.put(k.replace(in, "." + ANY + "."), v);
			}
			else if (banks && list(k))
			{
				JsonArray own = new JsonArray();
				for (JsonElement e : array(v))
				{
					if (profile.equals(owner(e)))
					{
						own.add(e);
					}
				}
				if (own.size() > 0)
				{
					copy.put(k, own.toString());
				}
			}
		});
		return copy;
	}

	/** [copy] into [all], for [profile]: loot added up, a bank or any other key only where there is none. */
	static void into(Map<String, String> all, Map<String, String> copy, String profile)
	{
		Map<String, String> named = new TreeMap<>();
		copy.forEach((k, v) ->
		{
			if (k.contains("." + ANY + "."))
			{
				named.put(k.replace("." + ANY + ".", "." + profile + "."), v);
			}
			else if (list(k))
			{
				JsonArray mine = array(all.get(k));
				boolean added = false;
				for (JsonElement e : array(v))
				{
					boolean here = false;
					for (JsonElement m : mine)
					{
						here |= m.equals(e) || name(e) == null && name(m) == null && profile.equals(owner(m)) && world(m).equals(world(e));
					}
					if (!here && owner(e) != null)
					{
						mine.add(e);
						added = true;
					}
				}
				if (added)
				{
					all.put(k, mine.toString());
				}
			}
		});
		SettingsFile.takeIn(all, named, false);
	}

	private static boolean list(String key)
	{
		return key.equals(BANKS + "currentList") || key.equals(BANKS + "snapshotList");
	}

	private static JsonArray array(String json)
	{
		try
		{
			JsonElement e = json == null ? null : new JsonParser().parse(json);
			return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
		}
		catch (RuntimeException e)
		{
			return new JsonArray();
		}
	}

	private static String text(JsonElement e, String key)
	{
		JsonObject o = e.isJsonObject() ? e.getAsJsonObject() : null;
		return o == null || !o.has(key) || !o.get(key).isJsonPrimitive() ? null : o.get(key).getAsString();
	}

	private static String owner(JsonElement bank)
	{
		String a = text(bank, "account");
		return a == null ? null : ConfigManager.profile(a);
	}

	private static String name(JsonElement bank)
	{
		return text(bank, "saveName");
	}

	private static String world(JsonElement bank)
	{
		return String.valueOf(text(bank, "world"));
	}

	private HistoryCopy()
	{
	}
}
