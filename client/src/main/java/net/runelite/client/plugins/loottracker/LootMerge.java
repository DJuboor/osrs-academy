package net.runelite.client.plugins.loottracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * academy: two saved records of one monster's loot made one. A record is told by the moment it was begun (first): two with the same one
 * are copies of each other, and the one with more kills is the later; two begun apart (an old game folder's and a new one's) hold
 * different kills, and are added up. from names the records added in, so none is added twice.
 */
public final class LootMerge
{
	public static boolean isLoot(String wholeKey)
	{
		return wholeKey.startsWith(LootTrackerConfig.GROUP + ".") && wholeKey.contains(".drops_");
	}

	/** [mine] and [theirs] (ConfigLoot's JSON) as one; the one that reads where the other does not. */
	public static String merge(String mine, String theirs)
	{
		JsonObject a = parse(mine), b = parse(theirs);
		if (b == null || mine.equals(theirs))
		{
			return mine;
		}
		if (a == null)
		{
			return theirs;
		}
		Set<String> from = begun(a), other = begun(b);
		if (other.stream().anyMatch(from::contains) || from.isEmpty() || other.isEmpty())
		{
			return b.get("kills").getAsInt() > a.get("kills").getAsInt() ? theirs : mine;
		}
		from.addAll(other);
		Map<Integer, Integer> drops = new LinkedHashMap<>();
		for (JsonObject o : new JsonObject[]{a, b})
		{
			JsonArray d = o.getAsJsonArray("drops");
			for (int i = 0; i + 1 < d.size(); i += 2)
			{
				drops.merge(d.get(i).getAsInt(), d.get(i + 1).getAsInt(), LootMerge::sum);
			}
		}
		JsonArray d = new JsonArray();
		drops.forEach((id, n) ->
		{
			d.add(new JsonPrimitive(id));
			d.add(new JsonPrimitive(n));
		});
		JsonArray f = new JsonArray();
		from.forEach(s -> f.add(new JsonPrimitive(s)));
		a.add("drops", d);
		a.add("from", f);
		a.addProperty("kills", sum(a.get("kills").getAsInt(), b.get("kills").getAsInt()));
		String first = min(text(a, "first"), text(b, "first")), last = max(text(a, "last"), text(b, "last"));
		a.addProperty("first", first);
		a.addProperty("last", last);
		return a.toString();
	}

	private static int sum(int a, int b)
	{
		return (int) Math.min(Integer.MAX_VALUE, (long) a + b);
	}

	private static JsonObject parse(String json)
	{
		try
		{
			JsonElement e = new JsonParser().parse(json);
			JsonObject o = e.isJsonObject() ? e.getAsJsonObject() : null;
			return o != null && o.has("kills") && o.has("drops") && o.get("drops").isJsonArray() ? o : null;
		}
		catch (RuntimeException e)
		{
			return null;
		}
	}

	private static Set<String> begun(JsonObject o)
	{
		Set<String> s = new LinkedHashSet<>();
		if (text(o, "first") != null)
		{
			s.add(text(o, "first"));
		}
		if (o.has("from") && o.get("from").isJsonArray())
		{
			o.getAsJsonArray("from").forEach(e -> s.add(e.getAsString()));
		}
		return s;
	}

	private static String text(JsonObject o, String key)
	{
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
	}

	private static java.time.Instant time(String s)
	{
		return java.time.Instant.parse(s);
	}

	private static String min(String a, String b)
	{
		return a == null ? b : b == null || time(a).isBefore(time(b)) ? a : b;
	}

	private static String max(String a, String b)
	{
		return a == null ? b : b == null || time(a).isAfter(time(b)) ? a : b;
	}

	private LootMerge()
	{
	}
}
