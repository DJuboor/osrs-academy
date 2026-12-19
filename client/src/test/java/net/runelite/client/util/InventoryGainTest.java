package net.runelite.client.util;

import static org.junit.Assert.assertEquals;

import net.runelite.api.Item;
import org.junit.Test;

public class InventoryGainTest
{
	private static final int SHRIMPS = 317, SHRIMPS_NOTED = 318, BAIT = 313;

	/** A batch of fish under one catch message counts every fish that entered the backpack, the noted ones too. */
	@Test
	public void aBatchCountsWhatEnteredTheBackpack()
	{
		InventoryGain gain = new InventoryGain();
		gain.tick(new Item[]{new Item(BAIT, 100)});
		gain.message();
		assertEquals(10, gain.tick(new Item[]{new Item(BAIT, 99), new Item(SHRIMPS, 1), new Item(SHRIMPS_NOTED, 9)}));
		assertEquals("a tick with no message counts nothing", 0, gain.tick(new Item[]{new Item(BAIT, 99), new Item(SHRIMPS, 2), new Item(SHRIMPS_NOTED, 9)}));
		gain.message();
		assertEquals("one a message where nothing rose (a full backpack)", 1, gain.tick(new Item[]{new Item(BAIT, 98), new Item(SHRIMPS, 2), new Item(SHRIMPS_NOTED, 9)}));
	}
}
