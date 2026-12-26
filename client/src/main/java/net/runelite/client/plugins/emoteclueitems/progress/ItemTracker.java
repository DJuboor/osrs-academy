/*
 * BSD 2-Clause License
 *
 * Copyright (c) 2020, Lars van Soest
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

package net.runelite.client.plugins.emoteclueitems.progress;

import lombok.NonNull;
import net.runelite.api.Item;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;

/**
 * Keeps track of items inside an item container.
 *
 * @see net.runelite.client.plugins.emoteclueitems.progress.InventoryMonitor
 * @since v2.0.0
 */
class ItemTracker
{
	private final IntUnaryOperator canonicalId;

	private final ArrayList<Item> items;

	public ItemTracker(final IntUnaryOperator canonicalId)
	{
		this.canonicalId = canonicalId;

		this.items = new ArrayList<>();
	}

	/**
	 * Returns a collection of all items in the container.
	 *
	 * @return The dictionary of items, the key represents the item id, and the value the amount.
	 */
	public Map<Integer, Integer> getItems()
	{
		return this.items.stream().filter(item -> item.getId() != -1).collect(Collectors.toMap(Item::getId, Item::getQuantity, Integer::sum));
	}

	/**
	 * Clears all item data.
	 */
	public void reset()
	{
		this.items.clear();
	}

	/**
	 * Writes items inside the container to the stored item data.
	 * <p>
	 * Returns a collection of item changes.
	 *
	 * @param items The items inside the container.
	 * @return The dictionary of items, the key represents the item id, and the value the amount changed.
	 */
	public Map<Integer, Integer> writeDeltas(
			@NonNull
			final Item[] items)
	{
		final HashMap<Integer, Integer> deltas = new HashMap<>();
		for (int i = 0; i < Math.max(items.length, this.items.size()); i++) // academy: a container here can come back shorter: the slots past its end are empty
		{
			if (this.items.size() == i)
			{
				this.items.add(new Item(-1, 0));
			}

			final Item previousItem = this.items.get(i);
			final Item currentItem = i < items.length ? this.canonicalize(items[i]) : new Item(-1, 0);
			this.items.set(i, currentItem);

			final int currentItemId = currentItem.getId();
			final int currentQuantity = currentItem.getQuantity();
			final int previousItemId = previousItem.getId();
			final int previousQuantity = previousItem.getQuantity();

			if (previousItemId != currentItemId)
			{
				if (previousItemId == -1)
				{
					deltas.put(currentItemId, deltas.getOrDefault(currentItemId, 0) + currentQuantity);
				}
				else if (currentItemId == -1)
				{
					deltas.put(previousItemId, deltas.getOrDefault(previousItemId, 0) - previousQuantity);
				}
				else
				{
					deltas.put(currentItemId, deltas.getOrDefault(currentItemId, 0) + currentQuantity);
					deltas.put(previousItemId, deltas.getOrDefault(previousItemId, 0) - previousQuantity);
				}
			}
			else if (previousQuantity != currentQuantity)
			{
				deltas.put(currentItemId, deltas.getOrDefault(currentItemId, 0) + (currentQuantity - previousQuantity));
			}
		}
		return deltas;
	}

	private Item canonicalize(final Item item)
	{
		// academy: a bank placeholder here is the item itself, with none of it
		return new Item(this.canonicalId.applyAsInt(item.getId()), item.getQuantity());
	}
}
