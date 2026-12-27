package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import net.runelite.api.Constants;
import net.runelite.api.Experience;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** One config serves every world, so the world played says its own tick and level curve (the server's Access). */
public class WorldPaceTest {
	private static final int TICK = 3991, CURVE = 3992;
	private final GlobalJsonConfig was = GlobalJsonConfig.instance;

	@Before
	public void theConfigIsExpresss() {
		GlobalJsonConfig.instance = new GlobalJsonConfig();
		GlobalJsonConfig.instance.tick_ms = 400;
		GlobalJsonConfig.instance.xp_curve_divisor = 10;
		GlobalJsonConfig.worldSaid();
	}

	@After
	public void putBack() {
		VarpDomain.varp[TICK] = VarpDomain.varp[CURVE] = 0;
		GlobalJsonConfig.instance = was;
		GlobalJsonConfig.worldSaid();
		java.util.Arrays.fill(PlayerSkillXpTable.baseLevels, 0);
		java.util.Arrays.fill(PlayerSkillXpTable.experience, 0);
	}

	/** Someone who runs east for 30 of a world's ticks: the 20 ms cycles they stand still in, once they are under way. */
	private static int stops(int worldTick) {
		Npc runner = new Npc();
		runner.setNpcType(new NpcType());
		runner.teleport(1, 10, 10, true);
		runner.currentAngle = 1536; // facing east
		int stops = 0, last = runner.xFine;
		for (int ms = 0, next = 0; ms < 30 * worldTick; ms += 20) {
			if (ms >= next) {
				next += worldTick;
				runner.move(2, 4);
				runner.move(2, 4);
			}
			NpcList.processMovement(runner);
			if (ms > 2 * worldTick && runner.xFine == last) {
				stops++;
			}
			last = runner.xFine;
		}
		return stops;
	}

	@Test
	public void aRunnerDoesNotStopBetweenTicksOnAWorldOfAnotherTick() {
		assertEquals("Express, whose config it is", 0, stops(400));
		assertTrue("Normal at Express's pace: " + stops(600), stops(600) > 100); // the fault, as a player saw it
		VarpDomain.set(600, TICK);
		assertEquals("Normal at its own", 0, stops(600));
		assertEquals(600, Constants.GAME_TICK_LENGTH);
		VarpDomain.set(400, TICK);
		assertEquals("a hop back to Express", 0, stops(400));
	}

	@Test
	public void theLevelsAreTheWorldsOwn() {
		int xp = Experience.getXpForLevel(50, 7.0); // level 50 on Normal
		PlayerSkillXpTable.experience[3] = xp;
		PlayerSkillXpTable.baseLevels[3] = PlayerSkillXpTable.level(3, xp);
		assertTrue(PlayerSkillXpTable.baseLevels[3] > 50);
		VarpDomain.set(700, CURVE);
		assertEquals(50, PlayerSkillXpTable.baseLevels[3]);
		assertEquals(xp, Experience.getXpForLevel(50));
		VarpDomain.reset(); // logged out: the config's again, until the next world says its own
		assertEquals(10.0, GlobalJsonConfig.xpCurveDivisor(), 0);
		assertEquals(400, GlobalJsonConfig.tickMs());
	}
}
