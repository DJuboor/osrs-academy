package net.runelite.client.plugins.itemstats;

import static net.runelite.client.plugins.itemstats.ItemStatChanges.Stat.HITPOINTS;
import static net.runelite.client.plugins.itemstats.ItemStatChanges.Stat.PRAYER;
import static net.runelite.client.plugins.itemstats.ItemStatChanges.Stat.RUN_ENERGY;
import static net.runelite.client.plugins.itemstats.ItemStatChanges.restores;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

// the world's values (content.data.consumables.Consumables) at 99 hitpoints and prayer
public class ItemStatChangesTest {
	private static ItemStatChanges.Levels levels(boolean holyWrench) {
		ItemStatChanges.Levels l = new ItemStatChanges.Levels();
		l.maxHitpoints = 99;
		l.maxPrayer = 99;
		l.defence = 60;
		l.holyWrench = holyWrench;
		return l;
	}

	@Test
	public void foodHealsItsAmount() {
		assertEquals(20, restores(385, HITPOINTS, levels(false))); // shark
		assertEquals(18, restores(3144, HITPOINTS, levels(false))); // cooked karambwan
		assertEquals(5, restores(2333, HITPOINTS, levels(false))); // half a redberry pie
		assertEquals(12, restores(5003, HITPOINTS, levels(false))); // cave eel: 8 to 12, at most
		assertEquals(10, restores(5988, HITPOINTS, levels(false))); // sweetcorn: 1 and 10%
		assertEquals(3, restores(1967, HITPOINTS, levels(false))); // Draynor cabbage over 50 defence
		assertEquals(12, restores(2195, HITPOINTS, levels(false))); // veg ball's id, not the chocolate bomb's
		assertEquals(0, restores(385, PRAYER, levels(false)));
	}

	@Test
	public void containersRestoreNothing() {
		assertEquals(0, restores(2313, HITPOINTS, levels(false))); // pie dish
		assertEquals(0, restores(1923, HITPOINTS, levels(false))); // bowl
		assertEquals(0, restores(6305, HITPOINTS, levels(false))); // skewer stick
	}

	@Test
	public void potionsRestorePrayerOfTheRealLevel() {
		assertEquals(31, restores(2434, PRAYER, levels(false))); // prayer potion: 7 + 25%
		assertEquals(33, restores(139, PRAYER, levels(true))); // with a holy wrench: 27%
		assertEquals(32, restores(3024, PRAYER, levels(true))); // super restore: 8 + 25%, no wrench
		assertEquals(32, restores(10931, PRAYER, levels(false))); // sanfew serum (1)
		assertEquals(10, restores(2450, PRAYER, levels(false))); // Zamorak brew: 10%, rounded up
		assertEquals(31, restores(11465, PRAYER, levels(false))); // prayer mix
		assertEquals(6, restores(11465, HITPOINTS, levels(false)));
	}

	@Test
	public void brewHealsPastTheMaximum() {
		assertEquals(16, restores(6685, HITPOINTS, levels(false))); // 2 + 15%
	}

	@Test
	public void energyRestoresPercent() {
		assertEquals(10, restores(3008, RUN_ENERGY, levels(false))); // energy potion
		assertEquals(20, restores(3022, RUN_ENERGY, levels(false))); // super energy (1)
		assertEquals(5, restores(4417, RUN_ENERGY, levels(false))); // guthix rest
		assertEquals(5, restores(4417, HITPOINTS, levels(false)));
	}
}
