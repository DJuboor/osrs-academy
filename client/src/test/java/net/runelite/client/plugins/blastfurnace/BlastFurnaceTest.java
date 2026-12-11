package net.runelite.client.plugins.blastfurnace;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BlastFurnaceTest
{
	@Test
	public void theGaugesNeedleIsTheTemperature()
	{
		assertEquals(0, BlastFurnacePlugin.temperature(2452));
		assertEquals(58, BlastFurnacePlugin.temperature(2452 + 58));
		assertEquals(100, BlastFurnacePlugin.temperature(2552));
		assertEquals(-1, BlastFurnacePlugin.temperature(-1)); // no animation
		assertEquals(-1, BlastFurnacePlugin.temperature(2553));
	}

	@Test
	public void dispenserStatesAreTheWorlds()
	{
		assertEquals("Empty", BlastFurnacePlugin.dispenser(0));
		assertEquals("Bars hot", BlastFurnacePlugin.dispenser(1));
		assertEquals("Cooling", BlastFurnacePlugin.dispenser(2));
		assertEquals("Bars ready", BlastFurnacePlugin.dispenser(3));
	}

	@Test
	public void beltNpcsAreTheirOres()
	{
		assertEquals(Integer.valueOf(453), BlastFurnacePlugin.ORE_NPCS.get(2562)); // coal
		assertEquals(Integer.valueOf(451), BlastFurnacePlugin.ORE_NPCS.get(2559)); // runite
		assertEquals(942, BarsOres.IRON_BAR.getVarbit());
		assertEquals(947, BarsOres.GOLD_BAR.getVarbit());
	}
}
