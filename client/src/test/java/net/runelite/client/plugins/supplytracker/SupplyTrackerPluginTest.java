package net.runelite.client.plugins.supplytracker;

import java.util.List;
import net.runelite.client.events.ServerNpcLoot;
import net.runelite.client.game.ItemStack;
import org.junit.Test;
import rt4.AcademyLoot;
import static org.junit.Assert.*;

public class SupplyTrackerPluginTest
{
	@Test public void oneSipAndUnknownPrice() throws Exception
	{
		SupplyTrackerPlugin plugin = new SupplyTrackerPlugin() {
			@Override int price(int id) { return id == 2434 ? 800 : 0; }
		};
		assertNull(AcademyLoot.parseSupply("academy-supply:2434|0|drink"));
		plugin.onSupplyUsed(AcademyLoot.parseSupply("academy-supply:2434|4|drink"));
		var spent = SupplyTrackerPlugin.class.getDeclaredField("spent");
		spent.setAccessible(true);
		assertEquals(200, spent.getDouble(plugin), 0);
		assertEquals(2, plugin.snapshot().size());
		plugin.onServerNpcLoot(new ServerNpcLoot(null, List.of(new ItemStack(1, 1))));
		assertEquals(5, plugin.snapshot().size());
		plugin.resetSession();
		assertTrue(plugin.snapshot().isEmpty());
	}
}
