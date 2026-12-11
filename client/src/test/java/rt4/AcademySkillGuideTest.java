package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AcademySkillGuideTest {
	@Test
	public void overloadAndDragonPickaxeAreListedInLevelOrder() {
		// Herblore's Potions tab ends with weapon poison++ (82) at row 38: the overload follows it
		AcademySkillGuide.Row overload = AcademySkillGuide.row(AcademySkillGuide.HERBLORE, 0, 39);
		assertEquals(96, overload.level);
		assertEquals(14713, overload.obj);
		assertEquals("Overload", overload.text.toString().split("<br>")[0]);
		assertNull(AcademySkillGuide.row(AcademySkillGuide.HERBLORE, 0, 38));
		assertEquals(38, AcademySkillGuide.index(AcademySkillGuide.HERBLORE, 0, 38));
		assertEquals(39, AcademySkillGuide.index(AcademySkillGuide.HERBLORE, 0, 40)); // past the script's last row: its end

		// Mining's Pickaxes tab: bronze to rune, then the Inferno Adze (41) at row 6; the dragon pickaxe follows
		AcademySkillGuide.Row pickaxe = AcademySkillGuide.row(AcademySkillGuide.MINING, 1, 7);
		assertEquals(61, pickaxe.level);
		assertEquals(14680, pickaxe.obj);
		assertEquals(7, AcademySkillGuide.index(AcademySkillGuide.MINING, 1, 8));
		assertEquals(7, AcademySkillGuide.index(AcademySkillGuide.MINING, 0, 7)); // the Ores tab is untouched
	}
}
