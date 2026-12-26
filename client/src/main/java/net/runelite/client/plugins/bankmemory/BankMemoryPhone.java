package net.runelite.client.plugins.bankmemory;

import java.awt.Color;
import java.awt.Image;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.runelite.client.game.ItemManager;
import net.runelite.client.util.QuantityFormatter;
import rt4.AcademyPhonePanel;

/** academy: the Current bank tab on the phone: the bank's worth, the search and the items. */
class BankMemoryPhone implements AcademyPhonePanel
{
	private static final Color GREY = new Color(0x9c9484);

	private static final int PICTURES_AT_ONCE = 24; // the rows are made again and again: a big bank's pictures come over a few times

	private final ItemManager itemManager;
	private String filter = "";
	private final Map<Long, Image> made = new HashMap<>();
	private volatile BankSave bank;
	private volatile List<ItemListEntry> items = List.of();

	BankMemoryPhone(ItemManager itemManager)
	{
		this.itemManager = itemManager;
	}

	/** The bank shown, or null; its items null when only its time is new. */
	void set(BankSave bank, List<ItemListEntry> items)
	{
		if (items != null)
		{
			this.items = items;
		}
		this.bank = bank;
	}

	@Override
	public String name()
	{
		return BankMemoryPlugin.NAME;
	}

	@Override
	public List<Row> rows()
	{
		List<Row> out = new ArrayList<>();
		BankSave of = bank;
		if (of == null)
		{
			out.add(new Row("Log in to a character and open a bank window to populate bank data for that character.").colour(GREY).wrapped());
			return out;
		}
		out.add(new Row("Search").note(filter.isEmpty() ? "Tap to look for an item" : "Tap to change it (nothing shows every item)").right(filter, Color.WHITE)
			.ask("An item's name", text -> filter = text.trim()));
		out.add(new Row("Grand Exchange value").right(total(true), null));
		out.add(new Row("High Alchemy value").right(total(false), null));
		out.add(new Row("Data from: " + of.getDateTimeString()).colour(GREY));
		out.add(Row.heading("Items"));
		int left = PICTURES_AT_ONCE;
		for (ItemListEntry item : FilterableItemListModel.filtered(items, filter.toLowerCase(Locale.ROOT)))
		{
			Row row = new Row(item.getItemName()).right(QuantityFormatter.formatNumber(item.getQuantity()), Color.LIGHT_GRAY);
			long key = (long) item.getItemId() << 32 | item.getQuantity();
			Image picture = made.get(key);
			if (picture == null && left-- > 0)
			{
				picture = itemManager.getImage(item.getItemId(), item.getQuantity(), item.getQuantity() > 1);
				made.put(key, picture);
			}
			out.add(row.icon(picture));
		}
		return out;
	}

	private String total(boolean ge)
	{
		return QuantityFormatter.formatNumber(items.stream().mapToLong(ge ? ItemListEntry::getGeValue : ItemListEntry::getHaValue).sum()) + " gp";
	}
}
