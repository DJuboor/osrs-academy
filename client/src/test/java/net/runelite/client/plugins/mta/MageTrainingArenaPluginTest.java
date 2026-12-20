package net.runelite.client.plugins.mta;

import net.runelite.api.Item;
import org.junit.Test;
import static org.junit.Assert.*;

public class MageTrainingArenaPluginTest
{
	@Test public void readsActualRotationEvenWhenThirtyIsAbsent()
	{
		assertEquals(2, MageTrainingArenaPlugin.best(new int[]{8, 10, 20, 5, 15}));
		assertEquals(-1, MageTrainingArenaPlugin.best(new int[]{-1, -1, 0}));
	}

	@Test public void graveyardValuesFollowBoneTypeOrdinal()
	{
		Item[] items = {new Item(6904, 1), new Item(6907, 2), new Item(6883, 1), new Item(-1, 0)};
		assertEquals(9, MageTrainingArenaPlugin.fruit(items));
	}
}
