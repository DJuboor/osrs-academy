package net.runelite.client.plugins.droptable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import lombok.Value;

/**
 * An NPC's drops in this world, read from the wiki's page JSON (GET /api/page/&lt;Name&gt;?world=&lt;id&gt;). The
 * page's "In this world" Drops table holds the page's own NPC's drops at the asking world's drop dials (rows of
 * "Item | Quantity | Rate | Value each"); a variant with its own ids (Goblin level 16) has only its drop links in the
 * page's "world" entries, with the table's base rates. A monster of Daemonheim drops by its level, so the page's
 * "dungeonDrops" holds a table per span of levels ("name", "levels", the "ids" it is for and "drops"), apart from the
 * world's table of a monster of the same name. The tables a monster shares with others (the rare drop table, gems, herbs,
 * seeds) and its clue scrolls are its "world" entry's "sharedDrops".
 */
@Value
class DropTable
{
	@Value
	static class Drop
	{
		String name;
		String quantity;
		String rate;
		String value; // coins each, "" when not known
		int item; // the item's id, -1: told by its name
	}

	/** An item of a table monsters share: its chance a kill, and with a ring of wealth on ("" where the ring counts nothing). */
	@Value
	static class SharedDrop
	{
		Drop drop;
		String ring;
	}

	/** A table a monster shares with others, or a clue scroll (no drops of its own, pictured by its item). */
	@Value
	static class Shared
	{
		Drop drop; // the table's name; its rate is the chance of a kill giving something from it
		String ring; // the same with a ring of wealth on, "" where the ring counts nothing
		String rolled; // the chance of the roll itself, "5/640"
		List<SharedDrop> drops;
	}

	String title;
	int level; // -1 unknown
	boolean worldRates;
	String dungeonLevels; // "1-25": the levels of Daemonheim's monsters the table is for; null outside it
	List<Drop> drops;
	List<Shared> shared;

	private static final String HEADER = "Item | Quantity | Rate | Value each";

	/** The page's drops for an NPC id (-1: the page's own NPC), or null if the page has none for it. */
	static DropTable parse(JsonObject page, int npcId)
	{
		String title = page.has("title") ? page.get("title").getAsString() : "";
		JsonArray world = page.has("world") && page.get("world").isJsonArray() ? page.getAsJsonArray("world") : new JsonArray();
		JsonObject own = null, variant = null;
		for (JsonElement e : world)
		{
			JsonObject w = e.getAsJsonObject();
			if (!"npc".equals(str(w, "kind")))
			{
				continue;
			}
			if (own == null)
			{
				own = w;
			}
			if (npcId >= 0 && w.has("ids") && has(w.getAsJsonArray("ids"), npcId))
			{
				variant = w;
			}
		}
		JsonArray dungeon = page.has("dungeonDrops") ? page.getAsJsonArray("dungeonDrops") : new JsonArray();
		for (JsonElement e : dungeon)
		{
			JsonObject t = e.getAsJsonObject();
			if (npcId >= 0 && has(t.getAsJsonArray("ids"), npcId))
			{
				return inDungeon(variant == null ? -1 : level(variant), t);
			}
		}
		if (npcId < 0 && dungeon.size() > 0 && rows(page).isEmpty())
		{
			return inDungeon(-1, dungeon.get(0).getAsJsonObject()); // only Daemonheim's: its weakest
		}
		if (own == null)
		{
			return null;
		}
		if (variant != null && variant != own)
		{
			List<Drop> drops = new ArrayList<>();
			for (JsonElement e : variant.has("links") ? variant.getAsJsonArray("links") : new JsonArray())
			{
				JsonObject l = e.getAsJsonObject();
				if ("drops".equals(str(l, "rel")))
				{
					drops.add(new Drop(nameOfSlug(str(l, "to")), str(l, "count"), str(l, "rate"), "", -1));
				}
			}
			return new DropTable(title, level(variant), false, null, drops, shared(variant));
		}
		return new DropTable(title, level(own), true, null, rows(page), shared(own));
	}

	/** One of the page's "dungeonDrops", for a monster of [level]. */
	private static DropTable inDungeon(int level, JsonObject table)
	{
		List<Drop> drops = new ArrayList<>();
		for (JsonElement e : table.getAsJsonArray("drops"))
		{
			JsonObject d = e.getAsJsonObject();
			drops.add(new Drop(str(d, "item"), str(d, "quantity"), str(d, "rate"), "", d.has("id") ? d.get("id").getAsInt() : -1));
		}
		return new DropTable(str(table, "name"), level, true, str(table, "levels"), drops, new ArrayList<>());
	}

	/** A monster's "sharedDrops"; none from a wiki that does not give them. */
	private static List<Shared> shared(JsonObject npc)
	{
		List<Shared> out = new ArrayList<>();
		for (JsonElement e : npc.has("sharedDrops") ? npc.getAsJsonArray("sharedDrops") : new JsonArray())
		{
			JsonObject t = e.getAsJsonObject();
			List<SharedDrop> drops = new ArrayList<>();
			for (JsonElement i : t.getAsJsonArray("drops"))
			{
				JsonObject d = i.getAsJsonObject();
				drops.add(new SharedDrop(new Drop(str(d, "item"), str(d, "quantity"), str(d, "rate"), str(d, "value").replace("\u2014", ""), id(d, "id")), str(d, "ring")));
			}
			out.add(new Shared(new Drop(str(t, "table"), str(t, "quantity"), str(t, "any"), "", id(t, "item")), str(t, "ring"), str(t, "rate"), drops));
		}
		return out;
	}

	/** A rate as a share of kills: "50/640" is "7.8%", "1/3,659" "0.027%", "1/128, 35/128" "0.78%, 27.3%"; "always", or one it cannot read, as it is. */
	static String percent(String rate)
	{
		return each(rate, p ->
		{
			java.math.BigDecimal n = java.math.BigDecimal.valueOf(p * 100);
			n = p >= 0.1 ? n.setScale(1, java.math.RoundingMode.HALF_UP) : n.round(new java.math.MathContext(2, java.math.RoundingMode.HALF_UP));
			return n.stripTrailingZeros().toPlainString() + "%";
		});
	}

	/** A rate as "1 in 12.8", "1 in 3,659". */
	static String oneIn(String rate)
	{
		return each(rate, p -> "1 in " + new java.text.DecimalFormat(p > 0.01 ? "#,##0.#" : "#,##0", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT)).format(1 / p));
	}

	private static String each(String rate, java.util.function.DoubleFunction<String> shown)
	{
		List<String> out = new ArrayList<>();
		for (String part : rate.split(", "))
		{
			String[] ab = part.replace(",", "").split("/", -1);
			try
			{
				double p = Double.parseDouble(ab[0]) / Double.parseDouble(ab[1]);
				out.add(p > 0 && p <= 1 ? shown.apply(p) : part);
			}
			catch (NumberFormatException | ArrayIndexOutOfBoundsException e)
			{
				out.add(part);
			}
		}
		return String.join(", ", out);
	}

	/** The line under the monster's name: which rates these are, or that it drops nothing. */
	String note(int world)
	{
		return drops.isEmpty() && shared.isEmpty() ? "Drops nothing in this world"
			: dungeonLevels != null ? "In Daemonheim, level " + dungeonLevels
			: worldRates ? "Rates on world " + world : "This variant's base rates";
	}

	private static boolean has(JsonArray ids, int id)
	{
		for (JsonElement e : ids)
		{
			if (e.getAsString().equals(String.valueOf(id)))
			{
				return true;
			}
		}
		return false;
	}

	/** The rows of the Drops table under "In this world" (the 2009 article's own Drops section comes before it). */
	static List<Drop> rows(JsonObject page)
	{
		List<Drop> drops = new ArrayList<>();
		boolean inWorld = false;
		for (JsonElement e : page.has("sections") ? page.getAsJsonArray("sections") : new JsonArray())
		{
			JsonObject s = e.getAsJsonObject();
			String heading = str(s, "heading");
			if ("In this world".equals(heading))
			{
				inWorld = true;
				continue;
			}
			if (!inWorld || !"Drops".equals(heading))
			{
				continue;
			}
			for (String line : str(s, "text").split("\n"))
			{
				String[] cols = line.split(" \\| ", -1);
				if (cols.length != 4 || line.equals(HEADER))
				{
					continue; // the header, and the "13 more" line between the table's halves
				}
				drops.add(new Drop(cols[0].trim(), cols[1].trim(), cols[2].trim(), cols[3].trim(), -1));
			}
			break;
		}
		return drops;
	}

	/**
	 * The cache's item for a drop's name: the name as the wiki writes it, else with its last words dropped one by one,
	 * since a wiki title that shares its name with other items carries an id or options ("Bow string (19152)", as a slug
	 * "Bow string 19152"; "Anti-dragon shield (Wear, Bind)"); -1 when none matches.
	 */
	static int itemOf(String name, java.util.Map<String, Integer> bySlug)
	{
		String s = slug(name);
		while (!s.isEmpty())
		{
			Integer id = bySlug.get(s);
			if (id != null)
			{
				return id;
			}
			int cut = s.lastIndexOf('-');
			s = cut < 0 ? "" : s.substring(0, cut);
		}
		return -1;
	}

	/** This table with each drop named as [name] gives it (the cache's own name, where it knows the item). */
	DropTable named(java.util.function.UnaryOperator<String> name)
	{
		List<Drop> out = new ArrayList<>();
		for (Drop d : drops)
		{
			out.add(new Drop(name.apply(d.getName()), d.getQuantity(), d.getRate(), d.getValue(), d.getItem()));
		}
		return new DropTable(title, level, worldRates, dungeonLevels, out, shared); // a shared table's items come with their ids and the game's names
	}

	/** "item/bronze-sq-shield" as a name, "Bronze sq shield". */
	static String nameOfSlug(String slug)
	{
		String s = slug.substring(slug.indexOf('/') + 1).replace('-', ' ');
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** A name as the wiki's slugs write it: lower case, apostrophes gone, other runs of non-letters a hyphen. */
	static String slug(String name)
	{
		return name.toLowerCase().replace("'", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
	}

	private static int level(JsonObject w)
	{
		JsonObject facts = w.has("facts") ? w.getAsJsonObject("facts") : null;
		return facts != null && facts.has("level") && facts.get("level").isJsonPrimitive() ? facts.get("level").getAsInt() : -1;
	}

	private static int id(JsonObject o, String key)
	{
		return o.has(key) ? o.get(key).getAsInt() : -1;
	}

	private static String str(JsonObject o, String key)
	{
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}
}
