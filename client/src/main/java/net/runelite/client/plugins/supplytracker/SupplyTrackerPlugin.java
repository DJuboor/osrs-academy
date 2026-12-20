package net.runelite.client.plugins.supplytracker;

import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ServerNpcLoot;
import net.runelite.client.events.SupplyUsed;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.util.QuantityFormatter;

@PluginDescriptor(name = "Supply Tracker", description = "Food, drinks and estimated NPC loot less supplies this session. Toggle off to reset.",
	tags = {"combat", "profit", "loot", "potions"}, enabledByDefault = false)
public class SupplyTrackerPlugin extends TickPanelPlugin
{
	@Inject private ItemManager items;
	int price(int id) { return items.getItemPrice(id); }
	private int bites, drinks, drops;
	private double spent;
	private long loot;
	private boolean missing;

	@Subscribe
	public void onSupplyUsed(SupplyUsed event)
	{
		if (event.isFood()) bites++;
		else drinks++;
		int price = price(event.getItemId());
		if (price > 0) spent += (double) price / event.getPortions();
		else missing = true;
	}

	@Subscribe
	public void onServerNpcLoot(ServerNpcLoot event)
	{
		drops++;
		for (ItemStack item : event.getItems())
		{
			int price = price(item.getId());
			if (price > 0) loot += (long) price * item.getQuantity();
			else missing = true;
		}
	}

	private static String gp(long amount)
	{
		return (amount < 0 ? "-" : "") + QuantityFormatter.quantityToStackSize(Math.abs(amount)) + " gp";
	}

	@Override protected List<LineComponent> snapshot()
	{
		if (bites + drinks == 0) return List.of();
		List<LineComponent> result = new ArrayList<>();
		if (bites > 0) result.add(line("Food", Integer.toString(bites)));
		if (drinks > 0) result.add(line("Drinks", Integer.toString(drinks)));
		result.add(line("Used", gp(Math.round(spent))));
		if (drops > 0)
		{
			result.add(line("Loot", gp(loot)));
			result.add(line("Net/drop", gp(Math.round((loot - spent) / drops))));
		}
		if (missing) result.add(line("Priced items only", ""));
		return result;
	}

	@Override protected void resetSession()
	{
		bites = drinks = drops = 0;
		spent = loot = 0;
		missing = false;
	}
}
