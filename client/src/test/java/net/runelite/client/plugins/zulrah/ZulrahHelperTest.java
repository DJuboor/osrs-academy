package net.runelite.client.plugins.zulrah;

import org.junit.Test;
import static net.runelite.client.plugins.zulrah.ZulrahHelperPlugin.Phase.*;
import static org.junit.Assert.*;

public class ZulrahHelperTest
{
	@Test public void distinguishCrimsonOnlyOnFourthFormAndHandleCycle()
	{
		ZulrahHelperPlugin p = new ZulrahHelperPlugin();
		p.observe(8720, 26, 1);
		p.observe(8721, 26, 1);
		p.observe(8722, 26, 1);
		p.observe(8722, 26, 1);
		assertNull(p.agreed(true));
		p.observe(8720, 26, 54);
		assertEquals(RED, p.agreed(true));
		p.observe(8721, 26, 1);
		p.observe(8722, 16, 63);
		p.observe(8720, 26, 54);
		p.observe(8722, 26, 54);
		assertEquals(JW, p.agreed(true));
		p.observe(8720, 16, 63);
		p.observe(8721, 26, 1);
		p.observe(8720, 26, 1);
		assertNull(p.agreed(true));
		p.observe(8722, 36, 63);
		assertEquals(GS, p.agreed(true));
		p.resetSession();
		assertNull(p.agreed(true));
	}

	@Test public void midFightPanelUsesVisibleServerPhase()
	{
		ZulrahHelperPlugin p = new ZulrahHelperPlugin();
		p.sync(2 << 4 | 3);
		assertNull(p.agreed(true));
		assertEquals("South or West", p.nextChoices());
		p.sync(6 << 4 | 1);
		assertEquals(CLOUD_S, p.agreed(false));
		p.sync(6 << 4 | 8);
		assertEquals(SNAKES_S, p.agreed(false));
		p.sync(9 << 4 | 4);
		assertEquals(JE, p.agreed(false));
		p.sync(0);
		assertNull(p.agreed(false));
	}

	@Test public void openingAndAlternatingPhases()
	{
		ZulrahHelperPlugin p = new ZulrahHelperPlugin();
		p.observe(8720, 26, 1);
		assertNull(p.agreed(true));
		p.observe(8720, 36, 63);
		assertEquals(RED, p.agreed(true));
		p.observe(8721, 26, 1);
		p.observe(8722, 16, 63);
		p.observe(8720, 26, 54);
		p.observe(8722, 36, 63);
		p.observe(8720, 26, 1);
		p.observe(8720, 16, 63);
		p.observe(8722, 26, 1);
		assertEquals(JE, p.agreed(true));
		p.observe(8720, 36, 63);
		assertEquals(MINIONS, p.agreed(true));
	}

	@Test public void westCloudsDistinguishSecondCrimson()
	{
		ZulrahHelperPlugin p = new ZulrahHelperPlugin();
		p.observe(8720, 26, 1);
		p.observe(8721, 26, 1);
		p.observe(8722, 26, 1);
		p.observe(8720, 16, 63);
		assertEquals(CLOUD_W, p.agreed(false));
		assertEquals(BS, p.agreed(true));
	}
}
