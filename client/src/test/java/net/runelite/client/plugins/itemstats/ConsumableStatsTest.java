package net.runelite.client.plugins.itemstats;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.EnumMap;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.Skill;
import org.junit.Test;

// the tooltip's lines as "relative absolute stat positivity", for a player at 99 in everything but what a test sets
public class ConsumableStatsTest {
	private static final class Player implements ConsumableStats.Levels {
		final Map<Skill, Integer> boosted = new EnumMap<>(Skill.class);
		int energy = 100;

		Player set(Skill skill, int level) {
			boosted.put(skill, level);
			return this;
		}

		@Override
		public int real(Skill skill) {
			return 99;
		}

		@Override
		public int boosted(Skill skill) {
			return boosted.getOrDefault(skill, 99);
		}

		@Override
		public int energy() {
			return energy;
		}

		@Override
		public boolean holyWrench() {
			return false;
		}
	}

	private static String lines(int itemId, Player p) {
		return ConsumableStats.changes(itemId, p).stream()
			.map(c -> String.format("%+d %d %s %s", c.relative, c.absolute, c.stat, c.positivity))
			.collect(Collectors.joining(", "));
	}

	private static String line(int itemId, Player p, String stat) {
		return ConsumableStats.changes(itemId, p).stream().filter(c -> c.stat.equals(stat))
			.map(c -> String.format("%+d %d %s", c.relative, c.absolute, c.positivity)).findFirst().orElse(null);
	}

	@Test
	public void steakTeaAndSuperPrayer() {
		assertEquals("+9 59 Hitpoints BETTER_UNCAPPED, +2 101 Strength BETTER_UNCAPPED", lines(16747, new Player().set(Skill.HITPOINTS, 50))); // cooked t-bone steak
		assertEquals("+3 53 Hitpoints BETTER_UNCAPPED, +3 102 Attack BETTER_UNCAPPED", lines(1978, new Player().set(Skill.HITPOINTS, 50))); // cup of tea
		assertEquals("+41 51 Prayer BETTER_UNCAPPED", lines(16520, new Player().set(Skill.PRAYER, 10))); // super prayer
	}

	@Test
	public void foodHealsUpToTheMaximum() {
		assertEquals("+20 70 Hitpoints BETTER_UNCAPPED", lines(385, new Player().set(Skill.HITPOINTS, 50))); // shark
		assertEquals("+9 99 Hitpoints BETTER_CAPPED", lines(385, new Player().set(Skill.HITPOINTS, 90)));
		assertEquals("+0 99 Hitpoints NO_CHANGE", lines(385, new Player()));
	}

	@Test
	public void boostsGoToTheRealLevelPlusTheBoost() {
		assertEquals("+19 118 Attack BETTER_UNCAPPED", lines(2436, new Player())); // super attack: 5 + 15%
		assertEquals("+5 118 Attack BETTER_CAPPED", lines(145, new Player().set(Skill.ATTACK, 113)));
		assertEquals("a level above the boost stays", "+0 120 Attack NO_CHANGE", lines(147, new Player().set(Skill.ATTACK, 120)));
	}

	@Test
	public void theBrewHealsPastTheMaximumAndDrainsTheOthers() {
		assertEquals("+16 115 Hitpoints BETTER_UNCAPPED, -9 90 Attack WORSE, -9 90 Strength WORSE, -9 90 Magic WORSE, -9 90 Ranged WORSE, +21 120 Defence BETTER_UNCAPPED",
			lines(6685, new Player()));
	}

	@Test
	public void rocktailHealsUpToTenPastTheMaximum() {
		assertEquals("+23 73 Hitpoints BETTER_UNCAPPED", lines(16529, new Player().set(Skill.HITPOINTS, 50)));
		assertEquals("+10 109 Hitpoints BETTER_CAPPED", lines(16529, new Player()));
		assertEquals("cavefish", "+20 70 Hitpoints BETTER_UNCAPPED", lines(16526, new Player().set(Skill.HITPOINTS, 50)));
	}

	@Test
	public void restoresBringDrainedLevelsBackToTheRealOnes() {
		Player drained = new Player().set(Skill.ATTACK, 50).set(Skill.PRAYER, 10);
		assertEquals("super restore: 8 + 25%", "+32 82 BETTER_UNCAPPED", line(3024, drained, "Attack"));
		assertEquals("+0 99 NO_CHANGE", line(3024, drained, "Defence"));
		assertEquals("+32 42 BETTER_UNCAPPED", line(3024, drained, "Prayer"));
		assertEquals("summoning potion: 7 + 25%", "+25 99 Summoning BETTER_CAPPED", lines(12140, new Player().set(Skill.SUMMONING, 74)));
	}

	@Test
	public void theZamorakBrewHurtsAndTheOverloadHits() {
		assertEquals("+21 120 Attack BETTER_UNCAPPED, +13 112 Strength BETTER_UNCAPPED, -11 88 Defence WORSE, -11 88 Hitpoints WORSE, +0 99 Prayer NO_CHANGE",
			lines(2450, new Player()));
		assertEquals("-50 49 WORSE", line(14713, new Player(), "Hitpoints"));
		assertEquals("+19 118 BETTER_UNCAPPED", line(14713, new Player(), "Magic"));
	}

	@Test
	public void runEnergyIsPercent() {
		Player p = new Player();
		p.energy = 85;
		assertEquals("+15 100 Run Energy BETTER_CAPPED", lines(3016, p)); // super energy: 20
	}

	@Test
	public void theMindBombAddsOneAboveFifty() {
		assertEquals("+3 102 BETTER_UNCAPPED", line(1907, new Player(), "Magic"));
		assertEquals("+2 42 BETTER_UNCAPPED", line(1907, new Player().set(Skill.MAGIC, 40), "Magic"));
	}

	@Test
	public void notAConsumableChangesNothing() {
		assertEquals("", lines(1351, new Player())); // bronze axe
	}

	@Test
	public void immunitiesLastAsTheWorldSets() {
		assertEquals("Duration: 1:30", ConsumableStats.durationTooltip(2446, 600)); // antipoison
		assertEquals("Duration: 6:00", ConsumableStats.durationTooltip(181, 600)); // super antipoison (3)
		assertEquals("antifire's 600 ticks", "Duration: 4:00", ConsumableStats.durationTooltip(2452, 400));
		assertEquals("Anti-venom: 0:45</br>Anti-poison: 12:00", ConsumableStats.durationTooltip(15710, 600));
		assertNull(ConsumableStats.durationTooltip(385, 600));
	}
}
