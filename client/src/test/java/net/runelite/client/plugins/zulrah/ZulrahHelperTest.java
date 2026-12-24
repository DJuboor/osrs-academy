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

	@Test public void tilesForNowAndNextWithTheirPrayers()
	{
		net.runelite.api.coords.WorldPoint middle = new net.runelite.api.coords.WorldPoint(1948, 2619, 0);
		ZulrahHelperPlugin p = new ZulrahHelperPlugin();
		p.sync(3 << 4 | 1); // Crimson A: green south, then red
		java.util.List<ZulrahHelperPlugin.Mark> m = p.marks(middle, p.agreed(false).prayer());
		assertEquals("one tile: the next phase is fought from it too", 1, m.size());
		assertEquals(new net.runelite.api.coords.WorldPoint(1944, 2624, 0), m.get(0).tile);
		assertEquals(1, m.get(0).prayer);
		p.sync(5 << 4 | 1); // blue west, then green south's clouds from the other pillar
		m = p.marks(middle, p.agreed(false).prayer());
		assertEquals(2, m.get(0).prayer);
		assertFalse(m.get(1).now);
		assertEquals(new net.runelite.api.coords.WorldPoint(1952, 2623, 0), m.get(1).tile);
		p.sync(2 << 4 | 3); // which crimson is not known: both tiles
		assertEquals(3, p.marks(middle, 2).size());
	}

	@Test public void theAlternatingPhasePraysTheOtherOfTheLastShot()
	{
		assertEquals(1, ZulrahHelperPlugin.prayer(JW, 0));
		assertEquals(2, ZulrahHelperPlugin.prayer(JW, 2040));
		assertEquals(1, ZulrahHelperPlugin.prayer(JE, 2042));
		assertEquals(-1, ZulrahHelperPlugin.prayer(RED, 0));
		assertEquals("a tile for every phase", 11 + 11 + 12 + 13, java.util.Arrays.stream(ZulrahHelperPlugin.STANDS).mapToInt(a -> a.length).sum());
	}
}
