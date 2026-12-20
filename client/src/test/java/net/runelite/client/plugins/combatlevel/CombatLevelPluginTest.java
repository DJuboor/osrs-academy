package net.runelite.client.plugins.combatlevel;

import org.junit.Test;
import static org.junit.Assert.*;

public class CombatLevelPluginTest
{
	@Test
	public void baseAndNextCombatUseTheWorldsRounding()
	{
		int[] fresh = {1, 1, 1, 10, 1, 1, 1};
		assertEquals(3, CombatLevelPlugin.level(fresh));
		assertEquals(2, CombatLevelPlugin.needed(fresh, 0));
		assertEquals(3, CombatLevelPlugin.needed(fresh, 2));
		assertEquals(5, CombatLevelPlugin.needed(fresh, 4));
		assertEquals(3, CombatLevelPlugin.needed(fresh, 5));
		assertEquals(3, CombatLevelPlugin.needed(fresh, 6));
		assertEquals(3, CombatLevelPlugin.level(fresh));
	}

	@Test
	public void cappedAndMixedBuilds()
	{
		int[] max = {99, 99, 99, 99, 99, 99, 99};
		assertEquals(126, CombatLevelPlugin.level(max));
		for (int i : new int[]{0, 2, 4, 5, 6})
		{
			assertEquals(0, CombatLevelPlugin.needed(max, i));
		}
		int[] pure = {1, 1, 1, 99, 1, 99, 1};
		assertEquals(72, CombatLevelPlugin.level(pure));
		assertEquals(0, CombatLevelPlugin.needed(pure, 6));
		assertEquals(146, CombatLevelPlugin.needed(pure, 0));
	}
}
