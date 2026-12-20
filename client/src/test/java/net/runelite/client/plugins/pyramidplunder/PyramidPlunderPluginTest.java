package net.runelite.client.plugins.pyramidplunder;

import org.junit.Test;
import static org.junit.Assert.*;

public class PyramidPlunderPluginTest
{
	@Test public void countdownUsesWorldSpeedAndRoundsUp()
	{
		assertEquals("5:00", PyramidPlunderPlugin.time(0, 600));
		assertEquals("3:20", PyramidPlunderPlugin.time(0, 400));
		assertEquals("0:01", PyramidPlunderPlugin.time(499, 400));
		assertEquals("0:00", PyramidPlunderPlugin.time(501, 600));
	}

	@Test public void skipsOpenUrnsAndSeparatesSnakes()
	{
		assertTrue(PyramidPlunderPlugin.lootable(16501));
		assertTrue(PyramidPlunderPlugin.lootable(16515));
		assertFalse(PyramidPlunderPlugin.lootable(16506));
		assertFalse(PyramidPlunderPlugin.lootable(16510));
	}
}
