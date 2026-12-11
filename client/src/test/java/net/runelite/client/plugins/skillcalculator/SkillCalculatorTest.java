package net.runelite.client.plugins.skillcalculator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import net.runelite.api.Experience;
import org.junit.Test;

public class SkillCalculatorTest
{
	@Test
	public void theCurveFollowsTheWorldsDivisor()
	{
		assertEquals(13_034_431, Experience.getXpForLevel(99, 7.0)); // RuneScape's
		assertEquals(998_458, Experience.getXpForLevel(99, 10.0)); // the academy worlds' flatter curve
	}

	@Test
	public void actionsNeededCountTheWorldsRateAndBonuses()
	{
		// logs at 25 XP on a 2.5x world: 62.5 each, 1 to 99 on the divisor-10 curve
		int logs = SkillCalculator.actionXpTenths(25, 1f, 2.5);
		assertEquals(625, logs);
		assertEquals(15_976, SkillCalculator.actionsNeeded(0, Experience.getXpForLevel(99, 10.0), logs));

		// with a 1.5x bonus, from 50 to 99
		int boosted = SkillCalculator.actionXpTenths(25, 1.5f, 2.5);
		assertEquals(10_308, SkillCalculator.actionsNeeded(Experience.getXpForLevel(50, 10.0), Experience.getXpForLevel(99, 10.0), boosted));

		assertEquals(0, SkillCalculator.actionsNeeded(500, 400, logs)); // already past the target
	}

	@Test
	public void everyCalculatorHasTheWorldsActions()
	{
		for (CalculatorType type : CalculatorType.values())
		{
			assertFalse(type.name(), type.getSkillActions().isEmpty());
		}
		CalculatorType.SkillAction logs = CalculatorType.WOODCUTTING.getSkillActions().stream()
			.filter(a -> a.getName().startsWith("Logs") && a.getIcon() == 1511).findFirst().orElseThrow();
		assertEquals(25f, logs.getXp(), 0);
		assertEquals(1, logs.getLevel());
	}
}
