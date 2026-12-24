package net.runelite.client.plugins.bankedexperience;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * academy: the banked XP of one skill, worked out from the world's answer (/api/banked-xp: the player's bank, and what
 * each item makes there at the player's rate) and the player's choices. As the hub plugin does, an item counts the ones
 * other items' choices make of it, so ore is the bar it becomes and never both; the other things a choice takes are its
 * secondaries, taken as had and listed with how many the bank holds.
 */
class BankedXp
{
	/** The world's answer. */
	static class Answer
	{
		String error;
		List<Item> items = Collections.emptyList();
		Map<Integer, Integer> banked = Collections.emptyMap();
	}

	static class Stack
	{
		int id;
		String name;
		int amount;
	}

	/** What [take] of an item is made into, with its secondaries, for [xp]. */
	static class Use
	{
		String name;
		int level;
		double xp;
		int take;
		Stack makes; // null: nothing (a bone buried)
		List<Stack> with = Collections.emptyList();
	}

	static class Item
	{
		int id;
		String name;
		int amount;
		List<Use> uses = Collections.emptyList();
	}

	/** A secondary: how many the choices need, and how many there are for them. */
	static class Need
	{
		String name;
		int needed;
		int banked;
	}

	private final Answer answer;
	private final int level;
	private final Map<Integer, Use> chosen = new HashMap<>();
	private final Predicate<Item> ignored;
	private final Map<Integer, Integer> amounts = new HashMap<>();

	/** [level]: the highest a use may need. [pick]: an item's chosen use, as its place in the item's list (-1: none chosen). */
	BankedXp(Answer answer, int level, ToIntFunction<Item> pick, Predicate<Item> ignored)
	{
		this.answer = answer;
		this.level = level;
		this.ignored = ignored;
		for (Item i : answer.items)
		{
			List<Use> can = uses(i);
			if (!can.isEmpty())
			{
				int at = pick.applyAsInt(i);
				Use picked = at < 0 ? null : i.uses.get(at);
				chosen.put(i.id, can.contains(picked) ? picked : can.get(0));
			}
		}
	}

	/** The uses the level allows. */
	List<Use> uses(Item item)
	{
		List<Use> out = new ArrayList<>(item.uses);
		out.removeIf(u -> u.level > level);
		return out;
	}

	/** The item's use, or null when the level allows none. */
	Use chosen(Item item)
	{
		return chosen.get(item.id);
	}

	boolean ignored(Item item)
	{
		return ignored.test(item);
	}

	/** The items to show: those in the bank, and those the choices make that go on into something. */
	List<Item> shown()
	{
		List<Item> out = new ArrayList<>(answer.items);
		out.removeIf(i -> amount(i) == 0 || i.amount == 0 && chosen(i) == null);
		return out;
	}

	/** How many of the item there are to use: the bank's and those made on the way. */
	int amount(Item item)
	{
		Integer known = amounts.get(item.id);
		if (known == null)
		{
			amounts.put(item.id, item.amount); // an item made of itself adds nothing
			known = item.amount + made(item.id);
			amounts.put(item.id, known);
		}
		return known;
	}

	private int made(int id)
	{
		int out = 0;
		for (Item i : answer.items)
		{
			Use u = chosen(i);
			if (u != null && u.makes != null && u.makes.id == id && !ignored(i))
			{
				out += amount(i) / u.take * u.makes.amount;
			}
		}
		return out;
	}

	double xp(Item item)
	{
		Use u = chosen(item);
		return u == null ? 0 : (double) (amount(item) / u.take) * u.xp;
	}

	double total()
	{
		double out = 0;
		for (Item i : answer.items)
		{
			if (!ignored(i))
			{
				out += xp(i);
			}
		}
		return out;
	}

	/** What the choices need beside the items themselves, by item id. One that is counted as an item of its own has none to spare. */
	Map<Integer, Need> secondaries()
	{
		Map<Integer, Need> out = new LinkedHashMap<>();
		for (Item i : answer.items)
		{
			Use u = chosen(i);
			int sets = u == null || ignored(i) ? 0 : amount(i) / u.take;
			if (sets == 0)
			{
				continue;
			}
			for (Stack s : u.with)
			{
				Need n = out.computeIfAbsent(s.id, id ->
				{
					Need made = new Need();
					made.name = s.name;
					boolean used = answer.items.stream().anyMatch(o -> o.id == id && chosen(o) != null && !ignored(o));
					made.banked = used ? 0 : answer.banked.getOrDefault(id, 0) + made(id);
					return made;
				});
				n.needed += sets * s.amount;
			}
		}
		return out;
	}
}
