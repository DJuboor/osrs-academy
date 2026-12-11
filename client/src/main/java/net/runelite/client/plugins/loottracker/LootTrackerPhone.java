package net.runelite.client.plugins.loottracker;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.client.util.QuantityFormatter;
import rt4.AcademyPhonePanel;

/**
 * The sidebar panel in the phone's form (rt4.AcademyPhonePanel): what each monster or event has dropped, the newest first,
 * its kills and its loot's Grand Exchange value, with every item and its count under it. The plugin hands it the same
 * records it hands the sidebar panel.
 */
final class LootTrackerPhone implements AcademyPhonePanel
{
	private static final Color GOLD = new Color(0xff, 0xd7, 0x00), GREY = new Color(0x9c, 0x94, 0x84);

	private final Map<String, LootTrackerRecord> records = new LinkedHashMap<>();
	private final Map<Long, java.awt.Image> pictures = new java.util.HashMap<>(); // an item and its count's picture, made once
	private final net.runelite.client.game.ItemManager itemManager;

	LootTrackerPhone(net.runelite.client.game.ItemManager itemManager)
	{
		this.itemManager = itemManager;
	}

	private java.awt.Image picture(LootTrackerItem item)
	{
		return pictures.computeIfAbsent((long) item.getId() << 32 | item.getQuantity(), k -> itemManager.getImage(item.getId(), item.getQuantity(), item.getQuantity() > 1));
	}

	synchronized void set(Collection<LootTrackerRecord> all)
	{
		records.clear();
		for (LootTrackerRecord r : all)
		{
			add(r);
		}
	}

	synchronized boolean has(Object type, String title)
	{
		return records.containsKey(type + ":" + title);
	}

	/** A drop: into its monster's record, which moves to the front. */
	synchronized void add(LootTrackerRecord r)
	{
		String key = r.getType() + ":" + r.getTitle();
		LootTrackerRecord had = records.remove(key);
		if (had != null)
		{
			had.merge(r);
		}
		else // its own copy: the sidebar panel merges into the record it is given
		{
			had = new LootTrackerRecord(r.getTitle(), r.getSubTitle(), r.getType(), r.getItems().clone(), r.getKills());
		}
		records.put(key, had);
	}

	@Override
	public String name()
	{
		return "Loot";
	}

	@Override
	public synchronized List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		if (records.isEmpty())
		{
			out.add(new Row("No loot yet").note("What you kill and open is listed here with what it dropped").colour(GREY));
			return out;
		}
		long all = 0;
		List<LootTrackerRecord> newest = new ArrayList<>(records.values());
		java.util.Collections.reverse(newest);
		List<Row> body = new ArrayList<>();
		for (LootTrackerRecord r : newest)
		{
			long total = 0;
			List<Row> items = new ArrayList<>();
			for (LootTrackerItem item : r.getItems())
			{
				if (item.isIgnored())
				{
					continue;
				}
				total += item.getTotalGePrice();
				items.add(new Row(item.getName() + (item.getQuantity() > 1 ? " x " + QuantityFormatter.formatNumber(item.getQuantity()) : ""))
					.right(item.getTotalGePrice() > 0 ? QuantityFormatter.quantityToStackSize(item.getTotalGePrice()) + " gp" : "", Color.LIGHT_GRAY)
					.icon(picture(item)));
			}
			all += total;
			body.add(Row.heading(r.getTitle() + " x " + QuantityFormatter.formatNumber(r.getKills()) + "   (" + QuantityFormatter.quantityToStackSize(total) + " gp)"));
			body.addAll(items);
		}
		out.add(new Row("Total value").right(QuantityFormatter.formatNumber(all) + " gp", GOLD));
		out.addAll(body);
		out.add(new Row("Clear this list").colour(new Color(0xe0, 0x60, 0x50)).tap(() -> set(java.util.Collections.emptyList())));
		return out;
	}
}
