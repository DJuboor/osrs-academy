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
 * page's "world" entries, with the table's base rates.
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
	}

	String title;
	int level; // -1 unknown
	boolean worldRates;
	List<Drop> drops;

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
			if (npcId >= 0 && w.has("ids"))
			{
				for (JsonElement id : w.getAsJsonArray("ids"))
				{
					if (id.getAsString().equals(String.valueOf(npcId)))
					{
						variant = w;
					}
				}
			}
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
					drops.add(new Drop(nameOfSlug(str(l, "to")), str(l, "count"), str(l, "rate"), ""));
				}
			}
			return new DropTable(title, level(variant), false, drops);
		}
		return new DropTable(title, level(own), true, rows(page));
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
				drops.add(new Drop(cols[0].trim(), cols[1].trim(), cols[2].trim(), cols[3].trim()));
			}
			break;
		}
		return drops;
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

	private static String str(JsonObject o, String key)
	{
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}
}
