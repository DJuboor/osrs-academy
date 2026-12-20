package net.runelite.client.plugins.inventoryvalue;

import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.util.QuantityFormatter;

@PluginDescriptor(name = "Inventory Value", description = "Free spaces and guide value of your backpack. Unpriced stacks are counted separately.",
	tags = {"ge", "loot", "skilling", "bank"}, enabledByDefault = false)
public class InventoryValuePlugin extends TickPanelPlugin
{
	@Inject private ItemManager items;

	@Override protected List<LineComponent> snapshot()
	{
		ItemContainer pack = client.getItemContainer(93);
		if (pack == null)
		{
			return List.of();
		}
		long total = 0;
		int used = 0, missing = 0;
		for (Item item : pack.getItems())
		{
			if (item.getId() < 0 || item.getQuantity() <= 0)
			{
				continue;
			}
			used++;
			ItemComposition def = items.getItemComposition(item.getId());
			int price = items.getItemPrice(def.getNote() == -1 ? item.getId() : def.getLinkedNoteId());
			if (price > 0)
			{
				total += (long) price * item.getQuantity();
			}
			else
			{
				missing++;
			}
		}
		LineComponent slots = line("Free slots", String.valueOf(28 - used));
		LineComponent value = line("GE", QuantityFormatter.quantityToStackSize(total) + " gp");
		return missing == 0 ? List.of(slots, value) : List.of(slots, value, line("Unpriced", String.valueOf(missing)));
	}
}
