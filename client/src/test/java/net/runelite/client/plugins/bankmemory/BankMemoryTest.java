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

import com.google.gson.Gson;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Item;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** Bank Memory: the original's tests of its comparison, numbers, search and store, on this port. */
public class BankMemoryTest
{
	private static BankItem i(int id, int quantity)
	{
		return new BankItem(id, quantity);
	}

	@Test
	public void differencesBetweenTwoBanks()
	{
		List<BankItem> data = List.of(i(1, 5), i(7, 2), i(3, 20), i(10, 10000), i(66, 4));
		List<BankItem> reordered = List.of(i(10, 10000), i(66, 4), i(7, 2), i(3, 20), i(1, 5));
		List<BankItem> different = List.of(i(1, 6), i(22, 67), i(7, 1), i(10, 5000), i(4, 66));
		assertEquals(List.of(), BankSave.differences(List.of(), List.of()));
		assertEquals(List.of(), BankSave.differences(data, data));
		assertEquals(List.of(), BankSave.differences(data, reordered));
		assertEquals(List.of(i(1, 1), i(7, -1), i(3, -20), i(10, -5000), i(66, -4), i(22, 67), i(4, 66)), BankSave.differences(data, different));
		assertEquals(List.of(i(1, -1), i(22, -67), i(7, 1), i(10, 5000), i(4, -66), i(3, 20), i(66, 4)), BankSave.differences(different, data));
		// one item in two stacks, as a bank here can hold it
		assertEquals(List.of(i(5, 1)), BankSave.differences(List.of(i(5, 1), i(5, 2)), List.of(i(5, 4))));
	}

	@Test
	public void valuesAsTheOriginalWritesThem()
	{
		Object[][] cases = {
			{1L, "1", "1"}, {9999L, "9,999", "9,999"}, {10000L, "10,000", "10K"}, {10001L, "10,001", "10K"}, {10101L, "10,101", "10.1K"},
			{123000L, "123,000", "123K"}, {999999L, "999,999", "999.99K"}, {1000001L, "1,000,001", "1M"}, {1020000L, "1,020,000", "1.02M"},
			{999999999L, "999,999,999", "999.99M"}, {808019000000L, "808,019,000,000", "808.01B"}};
		for (Object[] c : cases)
		{
			long value = (Long) c[0];
			ValueFormatter f = new ValueFormatter();
			assertEquals(c[1], f.format(value));
			assertEquals("-" + c[1], f.format(-value));
			assertEquals(c[2], f.formatAbbreviated(value));
			assertEquals("-" + c[2], f.formatAbbreviated(-value));
			f.setShowPositiveSign(true);
			assertEquals("+" + c[1], f.format(value));
			assertEquals("+" + c[2], f.formatAbbreviated(value));
		}
	}

	@Test
	public void searchFindsNamesHoldingTheText()
	{
		FilterableItemListModel model = new FilterableItemListModel();
		int[] changes = {0};
		model.addListDataListener(new javax.swing.event.ListDataListener()
		{
			@Override
			public void intervalAdded(javax.swing.event.ListDataEvent e)
			{
			}

			@Override
			public void intervalRemoved(javax.swing.event.ListDataEvent e)
			{
			}

			@Override
			public void contentsChanged(javax.swing.event.ListDataEvent e)
			{
				changes[0]++;
			}
		});
		ItemListEntry whip = new ItemListEntry(4151, "Abyssal whip", 1, 0, 0), lobster = new ItemListEntry(379, "Lobster", 9, 0, 0);
		model.setListContents(List.of(whip, lobster));
		assertEquals(2, model.getSize());
		model.applyFilter("WHI");
		assertEquals(1, model.getSize());
		assertEquals(whip, model.getElementAt(0));
		model.setListContents(List.of(lobster)); // the bank changes under the search
		assertEquals(0, model.getSize());
		model.applyFilter("");
		assertEquals(lobster, model.getElementAt(0));
		assertEquals(4, changes[0]);
	}

	@Test
	public void aBankIsItsItemsWithoutEmptySlotsAndPlaceholders()
	{
		BankSave save = BankSave.fromCurrentBank("Zezima", 5, new Item[]{new Item(995, 100), new Item(-1, 0), new Item(4151, 0), new Item(379, 3)});
		assertEquals(List.of(i(995, 100), i(379, 3)), save.getItemData());
		assertEquals("995,100,379,3", save.itemString());
		assertEquals(save.getItemData(), BankSave.parseItems(save.itemString()));
		assertEquals(List.of(), BankSave.parseItems(""));
		assertTrue(save.getDateTimeString(), save.getDateTimeString().matches("\\d\\d:\\d\\d:\\d\\d, \\d{1,2} \\S+ \\d{4}"));
	}

	private final Map<String, String> kept = new HashMap<>();
	private final Gson gson = new Gson();
	private int writes;

	/** The settings file, which a new store reads as the client does when started again. */
	private BankStore store()
	{
		return new BankStore(gson, new ConfigManager(null, gson)
		{
			@Override
			public String getConfiguration(String group, String key)
			{
				return kept.get(group + "." + key);
			}

			@Override
			public void setConfiguration(String group, String key, String value)
			{
				writes++;
				kept.put(group + "." + key, value);
			}
		}, Runnable::run);
	}

	private static BankSave bank(String name, int... items)
	{
		Item[] slots = new Item[items.length / 2];
		for (int k = 0; k < slots.length; k++)
		{
			slots[k] = new Item(items[2 * k], items[2 * k + 1]);
		}
		return BankSave.fromCurrentBank(name, 5, slots);
	}

	@Test
	public void eachCharacterHasOneCurrentBankAndTheLastViewedIsFirst()
	{
		BankStore store = store();
		store.saveCurrent(bank("Ann", 995, 1));
		store.saveCurrent(bank("Bob", 995, 2));
		store.saveCurrent(bank("ann", 995, 3)); // the same character
		assertEquals(2, store.currentBanks().size());
		assertEquals(List.of(i(995, 3)), store.current("Ann", 5).getItemData());
		int before = writes;
		assertFalse(store.viewed(store.current("Ann", 5)));
		assertEquals("nothing moved, nothing written", before, writes);
		assertTrue(store.viewed(store.current("Bob", 5)));

		BankStore again = store();
		assertEquals("Bob", again.currentBanks().get(0).getAccount());
		assertEquals(List.of(i(995, 3)), again.current("Ann", 5).getItemData());
		assertNull(again.current("Cat", 5));
	}

	@Test
	public void charactersOfOneNameOnTwoWorldsHaveABankEach()
	{
		kept.put("bankMemory.currentList", "[{\"account\":\"Ann\",\"items\":\"995,9\"}]"); // it did not note its world
		BankStore store = store();
		assertNull("another world's, for all it says", store.current("Ann", 5));
		store.saveCurrent(bank("Ann", 995, 1));
		store.saveCurrent(BankSave.fromCurrentBank("Ann", 6, new Item[]{new Item(995, 2)}));

		BankStore again = store();
		assertEquals(2, again.currentBanks().size());
		assertEquals(List.of(i(995, 1)), again.current("Ann", 5).getItemData());
		assertEquals(List.of(i(995, 2)), again.current("Ann", 6).getItemData());
		assertEquals("Ann, world 6", again.currentBanks().get(0).owner());
	}

	@Test
	public void snapshotsStayAsTheyWereUntilDeleted()
	{
		BankStore store = store();
		store.saveCurrent(bank("Ann", 995, 1));
		store.saveSnapshot("Before the trip", store.current("Ann", 5));
		store.saveCurrent(bank("Ann", 995, 2));

		BankStore again = store();
		BankSave snapshot = again.snapshots().get(0);
		assertEquals("Before the trip", snapshot.getSaveName());
		assertEquals(List.of(i(995, 1)), snapshot.getItemData());
		assertNotNull(again.withId(snapshot.getId()));
		again.delete(snapshot.getId());
		assertNull(again.withId(snapshot.getId()));
		assertTrue(store().snapshots().isEmpty());
		assertEquals(1, store().currentBanks().size());
	}

	@Test
	public void savesThatCannotBeReadAreLeftOut()
	{
		kept.put("bankMemory.currentList", "[{\"account\":\"Ann\",\"items\":\"995\"}]");
		assertTrue(store().currentBanks().isEmpty());
	}

	@Test
	public void aComparisonFollowsACurrentBankAndNotADeletedSnapshot()
	{
		BankSave old = bank("Ann", 995, 1), now = bank("Ann", 995, 2), snapshot = old.snapshot("s");
		assertEquals(now, BankDiffPanel.equivalent(old, List.of(now), List.of(snapshot)));
		assertEquals(snapshot, BankDiffPanel.equivalent(snapshot, List.of(now), List.of(snapshot)));
		assertNull(BankDiffPanel.equivalent(snapshot, List.of(now), List.of()));
	}

	@Test
	public void theSavesStayOnThisComputer()
	{
		assertFalse(ConfigManager.sharedKey("bankMemory.currentList"));
		assertTrue(ConfigManager.sharedKey("bankmemory.itemCountTooltips"));
	}
}
