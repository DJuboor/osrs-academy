package net.runelite.client.plugins.overheaddebug;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class OverheadDebugPluginTest
{
	@Test
	public void anNpcsLineNamesItsSpotAnimBasAnimationAndVarbit()
	{
		assertEquals("Guard [G: -1] [R: 1426] [A: 808] [Vb: -1]", OverheadDebugPlugin.text("Guard", -1, 1426, 808, -1));
	}
}
