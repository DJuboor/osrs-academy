package net.runelite.client.plugins.woodcutting;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import net.runelite.api.Constants;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

public class WoodcuttingTest {
	private static final int MAGIC = 1306, MAGIC_STUMP = 7401;
	private static final WorldPoint TILE = new WorldPoint(2702, 3397, 0);

	@Test
	public void aFelledTreesTimerEndsWhenTheTreeIsBack() {
		WoodcuttingPlugin plugin = new WoodcuttingPlugin();
		plugin.treeSeen(TILE, MAGIC, 1, 1, 0, 0);
		plugin.treeSeen(TILE, MAGIC_STUMP, 1, 1, 0, 0);
		assertEquals(1, plugin.getRespawns().size());

		plugin.treeSeen(TILE, MAGIC, 1, 1, 0, 0); // back before the 200 ticks are up
		assertTrue(plugin.getRespawns().isEmpty());
	}

	@Test
	public void theTimerTakesTheWorldsRespawnDial() {
		WoodcuttingPlugin plugin = new WoodcuttingPlugin();
		plugin.treeSeen(TILE, MAGIC, 1, 1, 200, 0);
		plugin.treeSeen(TILE, MAGIC_STUMP, 1, 1, 200, 0); // Express: respawns x2
		assertEquals(100 * Constants.GAME_TICK_LENGTH, plugin.getRespawns().get(0).getRespawnTime());
	}

	@Test
	public void theTimerCountsEveryoneOnline() { // the server's sum (WoodcuttingNode), bots among them
		assertEquals(50, Tree.respawnTicks(1276, 1342, 1));
		assertEquals(68, Tree.respawnTicks(1276, 1342, 730));
		assertEquals(100, Tree.respawnTicks(1276, 1342, 5000)); // a full world is 2,000
		WoodcuttingPlugin plugin = new WoodcuttingPlugin();
		plugin.treeSeen(TILE, MAGIC, 1, 1, 200, 1000);
		plugin.treeSeen(TILE, MAGIC_STUMP, 1, 1, 200, 1000);
		assertEquals(129 * Constants.GAME_TICK_LENGTH, plugin.getRespawns().get(0).getRespawnTime()); // 200 + 117 / 2, halved
	}
}
