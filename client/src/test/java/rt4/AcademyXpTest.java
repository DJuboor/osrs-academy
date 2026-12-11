package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyXpTest {
	private static int standard(int level) { // RuneScape's XP for a level
		int total = 0;
		for (int l = 1; l < level; l++) {
			total += (int) (Math.pow(2.0D, l / 7.0D) * 300.0D + l);
		}
		return total / 4;
	}

	private static String set(String text) {
		return AcademyXp.rewrite(JagString.of(text)).toString();
	}

	@Test
	public void theOpenTooltipsRemainderFollowsTheWorldsCurveAsXpComesIn() {
		GlobalJsonConfig saved = GlobalJsonConfig.instance;
		try {
			GlobalJsonConfig.instance = new GlobalJsonConfig();
			GlobalJsonConfig.instance.xp_curve_divisor = 10;
			PlayerSkillXpTable.rebuild();
			int skill = 12, level = 20, xp = PlayerSkillXpTable.xpLevelLookup[level - 2] + 10, next = PlayerSkillXpTable.xpLevelLookup[level - 1];
			PlayerSkillXpTable.experience[skill] = xp;
			PlayerSkillXpTable.baseLevels[skill] = level;
			// script 547 builds the tooltip: each label, then its figure on RuneScape's curve
			set("Current Xp:");
			assertEquals(String.format("%,d", xp), set(String.format("%,d", xp)));
			set("Next level:");
			assertEquals(String.format("%,d", next), set(String.format("%,d", standard(level + 1))));
			set("Remainder:");
			assertEquals(String.format("%,d", next - xp), set(String.format("%,d", standard(level + 1) - xp)));
			// script 548, on XP at the same level: the XP and the remainder again, without labels
			xp += 25;
			PlayerSkillXpTable.experience[skill] = xp;
			assertEquals(String.format("%,d", xp), set(String.format("%,d", xp)));
			assertEquals(String.format("%,d", next - xp), set(String.format("%,d", standard(level + 1) - xp)));
			assertEquals("any other bare figure is left alone", "7", set("7"));
		} finally {
			GlobalJsonConfig.instance = saved;
			PlayerSkillXpTable.rebuild();
		}
	}
}
