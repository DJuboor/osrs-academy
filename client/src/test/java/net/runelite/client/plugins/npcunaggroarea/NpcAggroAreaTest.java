package net.runelite.client.plugins.npcunaggroarea;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

public class NpcAggroAreaTest {
	@Test
	public void theTimerIsTheWorldsRegion() {
		// RegionManager keys a region by x >> 6 << 8 | y >> 6, on every plane
		assertEquals(12850, NpcAggroAreaPlugin.regionOf(new WorldPoint(3222, 3218, 0))); // Lumbridge
		assertEquals(12850, NpcAggroAreaPlugin.regionOf(new WorldPoint(3205, 3209, 2)));
		assertEquals(12851, NpcAggroAreaPlugin.regionOf(new WorldPoint(3222, 3264, 0)));
	}

	@Test
	public void theWildernessNeverTolerates() {
		assertTrue(NpcAggroAreaPlugin.isInWilderness(new WorldPoint(3100, 3600, 0)));
		assertTrue(NpcAggroAreaPlugin.isInWilderness(new WorldPoint(3100, 9950, 0))); // under Edgeville's part
		assertFalse(NpcAggroAreaPlugin.isInWilderness(new WorldPoint(3093, 3491, 0))); // Edgeville
	}
}
