package net.runelite.client.plugins.runenergy;

import org.junit.Test;
import static org.junit.Assert.*;

public class RunEnergyPluginTest
{
	@Test
	public void roundsUpToAWholeTickAndThenAWholeSecond()
	{
		assertEquals(0, RunEnergyPlugin.seconds(100, 1, 400));
		assertEquals(174, RunEnergyPlugin.seconds(0, 1, 600));
		assertEquals(116, RunEnergyPlugin.seconds(0, 1, 400));
		assertEquals(51, RunEnergyPlugin.seconds(0, 99, 400));
		assertEquals(2, RunEnergyPlugin.seconds(99, 1, 400));
	}

	@Test
	public void countsWithOsrsRatesWhereTheWorldHasThem()
	{
		assertEquals(0, RunEnergyPlugin.osrsSeconds(100, 1, 600));
		assertEquals(401, RunEnergyPlugin.osrsSeconds(0, 1, 600)); // the wiki's 6:40, in whole ticks
		assertEquals(300, RunEnergyPlugin.osrsSeconds(0, 50, 600));
		assertEquals(251, RunEnergyPlugin.osrsSeconds(0, 99, 600)); // 4:10
	}
}
