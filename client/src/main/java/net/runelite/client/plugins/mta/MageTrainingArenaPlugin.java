package net.runelite.client.plugins.mta;

import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Skill;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;
import rt4.AcademyRuneLiteClient;

@PluginDescriptor(name = "Mage Training Arena", description = "Track room points, the best alch, bonus shapes, graveyard fruit and maze streaks.",
	tags = {"mta", "magic", "pizazz"}, enabledByDefault = false)
public class MageTrainingArenaPlugin extends TickPanelPlugin
{
	@Inject private MageTrainingArenaConfig config;
	private static final String[] GOODS = {"Leather boots", "Addy kite", "Addy helm", "Emerald", "Rune longsword"};
	private static final String[] SHAPES = {"Cube", "Cylinder", "Pentamid", "Icosahedron"};

	private boolean visible(int group, int child)
	{
		int id = group << 16 | child;
		return AcademyRuneLiteClient.componentShown(id) && client.getComponentBounds(id) != null;
	}

	private static int number(int group, int child)
	{
		String value = AcademyRuneLiteClient.componentText(group << 16 | child);
		if (value == null) return -1;
		try { return Integer.parseInt(value.trim().replace(",", "")); }
		catch (NumberFormatException e) { return -1; }
	}

	static int best(int[] prices)
	{
		int at = -1;
		for (int i = 0; i < prices.length; ++i)
			if (prices[i] > 0 && (at < 0 || prices[i] > prices[at])) at = i;
		return at;
	}

	static int count(Item[] items, int id)
	{
		int n = 0;
		for (Item item : items) if (item.getId() == id) n += item.getQuantity();
		return n;
	}

	static int fruit(Item[] items)
	{
		int n = 0;
		for (int i = 1; i <= 4; i++) n += count(items, 6903 + i) * i;
		return n;
	}

	@Override protected List<LineComponent> snapshot()
	{
		// Read the room's own visible interface. Loaded text alone can be stale after leaving.
		int room = visible(194, 3) ? 194 : visible(195, 9) ? 195 : visible(196, 12) ? 196 : visible(198, 4) ? 198 : 0;
		if (room == 0) return List.of();
		int points = number(room, room == 194 ? 3 : room == 195 ? 9 : room == 196 ? 12 : 4);
		List<LineComponent> lines = new ArrayList<>();
		if (points >= 0)
		{
			lines.add(line("Pizazz", Integer.toString(points)));
			MageTrainingArenaConfig.Goal goal = config.reward();
			if (goal != MageTrainingArenaConfig.Goal.NONE)
				lines.add(line(goal.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '), goal.remaining(room, points) + " left"));
		}
		if (room == 198)
		{
			int solved = number(198, 7);
			if (solved >= 0) lines.add(line("Maze streak", solved + " / 5"));
			return lines;
		}
		ItemContainer pack = client.getItemContainer(93);
		if (pack == null) return lines;
		Item[] items = pack.getItems();
		if (room == 194)
		{
			int[] prices = new int[GOODS.length];
			for (int i = 0; i < prices.length; i++)
			{
				prices[i] = number(194, 9 + i);
				if (visible(194, 14 + i)) lines.add(line("Free cast", GOODS[i]));
			}
			int target = best(prices);
			if (target >= 0) lines.add(line(GOODS[target], prices[target] + " coins"));
			lines.add(line("Coins held", Integer.toString(count(items, 8890))));
		}
		else if (room == 195)
		{
			for (int i = 0; i < SHAPES.length; i++)
				if (visible(195, i + 1)) lines.add(line("Bonus", SHAPES[i]));
			lines.add(line("Orbs held", Integer.toString(count(items, 6902))));
		}
		else
		{
			int available = 28;
			for (Item item : items) if (item.getId() >= 0 && (item.getId() < 6904 || item.getId() > 6907)) available--;
			int produced = fruit(items);
			lines.add(line("Fruit held", Integer.toString(count(items, 1963) + count(items, 6883))));
			lines.add(line("From bones", produced > available ? produced + " (pack full)" : Integer.toString(produced)));
			if (client.getBoostedSkillLevel(Skill.HITPOINTS) <= 5) lines.add(line("Low HP", "Eat fruit"));
		}
		return lines;
	}
}
