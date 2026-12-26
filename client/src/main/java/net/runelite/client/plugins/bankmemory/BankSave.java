/*
 * Copyright (c) 2020, Samuel Holloway
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.bankmemory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import lombok.Value;
import net.runelite.api.Item;

/** A bank as it was at one time: an account's current one (no name), or a snapshot under the name the player gave it. */
@Value
class BankSave
{
	private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss, d MMM uuuu");
	private static final AtomicLong IDS = new AtomicLong();

	/** This run's only: a save read again gets another. */
	long id = IDS.incrementAndGet();
	/** academy: the character's name (530 has no account ids to look a name up for). */
	String account;
	/** academy: each world has its own characters; 0 for a save that did not note its world. */
	int world;
	String saveName;
	String dateTimeString;
	List<BankItem> itemData;

	/** The bank's container as the world sent it, without its empty slots and placeholders (an item at amount 0). */
	static BankSave fromCurrentBank(String account, int world, Item[] contents)
	{
		List<BankItem> items = new ArrayList<>();
		for (Item item : contents)
		{
			if (item.getId() >= 0 && item.getQuantity() > 0)
			{
				items.add(new BankItem(item.getId(), item.getQuantity()));
			}
		}
		return new BankSave(account, Math.max(0, world), null, DATE_FORMATTER.format(LocalDateTime.now()), List.copyOf(items));
	}

	BankSave snapshot(String name)
	{
		return new BankSave(account, world, name, dateTimeString, itemData);
	}

	boolean isOf(String name, int world)
	{
		return account.equalsIgnoreCase(name) && this.world == world;
	}

	/** Whose bank it is, as the lists show it. */
	String owner()
	{
		return world == 0 ? account : account + ", world " + world;
	}

	/** How many of each item, by id: a bank here can hold one item in two stacks (their charges differ). */
	static Map<Integer, Integer> counts(List<BankItem> items)
	{
		Map<Integer, Integer> counts = new LinkedHashMap<>();
		for (BankItem i : items)
		{
			counts.merge(i.getItemId(), i.getQuantity(), (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
		}
		return counts;
	}

	/**
	 * The differences between two item lists, in the order the items have in the 'before' list, then in the 'after' list
	 * for those only there.
	 */
	static List<BankItem> differences(List<BankItem> before, List<BankItem> after)
	{
		Map<Integer, Integer> was = counts(before), is = counts(after);
		List<BankItem> results = new ArrayList<>();
		was.forEach((id, quantity) ->
		{
			int diff = is.getOrDefault(id, 0) - quantity;
			if (diff != 0)
			{
				results.add(new BankItem(id, diff));
			}
		});
		is.forEach((id, quantity) ->
		{
			if (!was.containsKey(id))
			{
				results.add(new BankItem(id, quantity));
			}
		});
		return results;
	}

	/** The items as the settings hold them: "id,quantity,id,quantity". */
	String itemString()
	{
		return itemData.stream().map(i -> i.getItemId() + "," + i.getQuantity()).collect(Collectors.joining(","));
	}

	static List<BankItem> parseItems(String text)
	{
		if (text == null || text.isEmpty())
		{
			return List.of();
		}
		String[] numbers = text.split(",");
		if (numbers.length % 2 != 0)
		{
			throw new IllegalArgumentException("an item without its quantity");
		}
		List<BankItem> items = new ArrayList<>();
		for (int i = 0; i < numbers.length; i += 2)
		{
			items.add(new BankItem(Integer.parseInt(numbers[i]), Integer.parseInt(numbers[i + 1])));
		}
		return List.copyOf(items);
	}
}
