package net.runelite.client.plugins.emoteclueitems.progress;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import java.util.List;
import net.runelite.api.Item;
import net.runelite.client.plugins.emoteclueitems.EmoteClueItemsConfig;
import org.junit.Test;

/** academy: what the collection log counts, over the bank, inventory, worn items and the group's storage. */
public class InventoryMonitorTest
{
	private static final int COIF = 1169, COIF_NOTE = 1170, STAFF = 1379, LOBSTER = 379, EMPTY = -1;

	private final InventoryMonitor monitor = new InventoryMonitor(new EmoteClueItemsConfig()
	{
		@Override
		public boolean trackGroupStorage()
		{
			return true;
		}
	}, id -> id == COIF_NOTE ? COIF : id);

	@Test
	public void countsOneItemOverEveryContainer()
	{
		assertEquals(List.of(new Item(COIF, 3)), change(95, COIF, 3, LOBSTER, 50));
		assertEquals(List.of(new Item(COIF, 5)), change(93, EMPTY, 0, COIF_NOTE, 2));
		assertEquals(List.of(new Item(COIF, 6)), change(94, COIF, 1));
		assertEquals(List.of(new Item(COIF, 10)), change(InventoryMonitor.GROUP_STORAGE, COIF, 4));
		assertEquals(List.of(), change(94, COIF, 1));
		assertEquals(List.of(new Item(COIF, 9)), change(94, EMPTY, 0));
	}

	@Test
	public void aBankPlaceholderIsNone()
	{
		change(95, COIF, 1);
		assertEquals(List.of(new Item(COIF, 0)), change(95, COIF, 0));
	}

	@Test
	public void movingAnItemWithinTheBankChangesNothingAndAShorterBankLosesItsEnd()
	{
		change(95, COIF, 2, STAFF, 1);
		assertTrue(change(95, STAFF, 1, COIF, 2).stream().allMatch(i -> i.getQuantity() == (i.getId() == COIF ? 2 : 1)));
		assertEquals(List.of(new Item(COIF, 0)), change(95, STAFF, 1));
	}

	@Test
	public void anUntrackedInterfaceIsTakenOutAndNotSeen()
	{
		change(95, COIF, 3);
		change(93, COIF, 1);
		assertTrue(monitor.getHasSeenBank());
		assertEquals(List.of(new Item(COIF, 1)), monitor.toggleBankTracking(false));
		assertFalse(monitor.getHasSeenBank());
		assertNull(change(95, COIF, 3));
		assertNull(monitor.toggleBankTracking(true));
		assertEquals(List.of(new Item(COIF, 4)), change(95, COIF, 3));
	}

	private List<Item> change(int container, int... idsAndCounts)
	{
		Item[] items = new Item[idsAndCounts.length / 2];
		for (int i = 0; i < items.length; i++)
		{
			items[i] = new Item(idsAndCounts[2 * i], idsAndCounts[2 * i + 1]);
		}
		return monitor.fetchEmoteClueItemChanges(container, items);
	}
}
