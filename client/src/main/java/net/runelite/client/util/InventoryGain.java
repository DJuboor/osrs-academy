package net.runelite.client.util;

import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;

/**
 * academy: what entered the backpack in a game tick. A world's batch dial (the server's platform.scaling.Batching) gives
 * a batch an action, the extras noted, under the one message a single catch, log or ore has: the skilling plugins count
 * this rise on the tick of their message, not one a message.
 */
public final class InventoryGain
{
	private static final int INVENTORY = 93;

	private Map<Integer, Integer> last;
	private int messages;

	/** One of the plugin's messages this tick (a catch, a log, an ore). */
	public void message()
	{
		messages++;
	}

	/**
	 * At a game tick: how many the tick's messages count, the items that entered the backpack since the last tick (each
	 * stack's rise, noted ones too), and never fewer than the messages (what fell to the floor was still caught).
	 */
	public int tick(Client client)
	{
		ItemContainer inv = client.getItemContainer(INVENTORY);
		return tick(inv == null ? null : inv.getItems());
	}

	int tick(Item[] items)
	{
		Map<Integer, Integer> now = new HashMap<>();
		if (items != null)
		{
			for (Item item : items)
			{
				if (item != null && item.getId() >= 0 && item.getQuantity() > 0)
				{
					now.merge(item.getId(), item.getQuantity(), Integer::sum);
				}
			}
		}
		int risen = 0;
		if (last != null)
		{
			for (Map.Entry<Integer, Integer> e : now.entrySet())
			{
				risen += Math.max(0, e.getValue() - last.getOrDefault(e.getKey(), 0));
			}
		}
		last = now;
		int counted = messages == 0 ? 0 : Math.max(messages, risen);
		messages = 0;
		return counted;
	}
}
