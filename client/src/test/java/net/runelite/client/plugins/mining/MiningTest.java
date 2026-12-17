package net.runelite.client.plugins.mining;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import net.runelite.api.Constants;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

public class MiningTest {
	private static final int RUNITE = 2107, EMPTY = 452;
	private static final WorldPoint TILE = new WorldPoint(3059, 3884, 0);

	@Test
	public void aMinedRocksTimerEndsWhenTheOreIsBack() {
		MiningPlugin plugin = new MiningPlugin();
		plugin.rockSeen(TILE, RUNITE, 150, 0);
		plugin.rockSeen(TILE, EMPTY, 150, 0);
		assertEquals(Math.round(1250 / 1.5f) * Constants.GAME_TICK_LENGTH, plugin.getRespawns().get(0).getRespawnTime());

		plugin.rockSeen(TILE, RUNITE, 150, 0);
		assertTrue(plugin.getRespawns().isEmpty());
	}

	@Test
	public void theTimerCountsEveryoneOnline() { // the server's sum (MiningNode), bots among them
		MiningPlugin plugin = new MiningPlugin();
		plugin.rockSeen(TILE, RUNITE, 100, 800);
		plugin.rockSeen(TILE, EMPTY, 100, 800);
		assertEquals(1750 * Constants.GAME_TICK_LENGTH, plugin.getRespawns().get(0).getRespawnTime());
	}
}
