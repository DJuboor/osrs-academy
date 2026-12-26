package net.runelite.client.plugins.bankmemory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.ImageIcon;
import net.runelite.api.ItemComposition;
import net.runelite.client.game.ItemManager;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * academy: the items' names, prices and pictures for the lists. The original asks for every item's picture each time the
 * bank changes; here one is made when its row is first drawn, and the last ones are kept.
 */
@Singleton
class BankItems
{
	private static final int PICTURES = 256; // some twenty rows show at once

	private static final class Definition
	{
		String name;
		int highAlch;
		int unnoted;
	}

	@Inject
	private ItemManager itemManager;

	private final Map<Integer, Definition> definitions = new HashMap<>();
	private final Map<Long, ImageIcon> pictures = new LinkedHashMap<>(16, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, ImageIcon> eldest)
		{
			return size() > PICTURES;
		}
	};

	private Definition definition(int id)
	{
		return definitions.computeIfAbsent(id, i ->
		{
			ItemComposition item = itemManager.getItemComposition(i);
			Definition d = new Definition();
			d.name = item.getName();
			d.highAlch = item.getHaPrice();
			d.unnoted = item.getNote() == -1 ? i : item.getLinkedNoteId();
			return d;
		});
	}

	/** On the game's thread, as the cache's definitions are. */
	int unnoted(int id)
	{
		return definition(id).unnoted;
	}

	/** On the game's thread, as the cache's definitions are. */
	List<ItemListEntry> entries(List<BankItem> items)
	{
		List<ItemListEntry> entries = new ArrayList<>(items.size());
		for (BankItem i : items)
		{
			Definition d = definition(i.getItemId());
			ItemManager.Price price = itemManager.getPrice(i.getItemId());
			long highAlch = price != null && price.getHighAlch() > 0 ? price.getHighAlch() : d.highAlch; // the world's own, as Item Prices shows it
			entries.add(new ItemListEntry(i.getItemId(), d.name, i.getQuantity(),
				(long) itemManager.getItemPrice(i.getItemId()) * i.getQuantity(), highAlch * i.getQuantity()));
		}
		return entries;
	}

	/** An item's picture, with its count if [counted]; [loaded] runs when one still to be drawn is. */
	synchronized ImageIcon picture(int id, int quantity, boolean counted, Runnable loaded)
	{
		long key = (long) id << 33 | (quantity & 0xFFFFFFFFL) << 1 | (counted ? 1 : 0);
		ImageIcon picture = pictures.get(key);
		if (picture == null)
		{
			AsyncBufferedImage image = itemManager.getImage(id, quantity, counted);
			image.onLoaded(loaded);
			picture = new ImageIcon(image);
			pictures.put(key, picture);
		}
		return picture;
	}

	/** The items as tab separated values; on the game's thread. */
	String table(List<BankItem> items)
	{
		StringBuilder sb = new StringBuilder("Item id\tItem name\tItem quantity").append(System.lineSeparator());
		for (BankItem i : items)
		{
			sb.append(i.getItemId()).append('\t').append(definition(i.getItemId()).name).append('\t').append(i.getQuantity()).append(System.lineSeparator());
		}
		return sb.toString();
	}
}
