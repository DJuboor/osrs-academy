package net.runelite.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import net.runelite.client.ui.SkillColor;
import org.junit.Test;

/**
 * Dungeoneering is a skill like the others in the client's lists (XP tracker, XP drops, the skill icons): the world's
 * skill 24, after 530's Summoning, so the stat packets of index 24 reach RuneLite as Dungeoneering.
 */
public class DungeoneeringSkillTest {
	@Test
	public void dungeoneeringIsTheWorldsSkill24() {
		assertEquals(25, Skill.values().length);
		assertEquals(23, Skill.SUMMONING.ordinal());
		assertEquals(24, Skill.DUNGEONEERING.ordinal());
		assertEquals("Dungeoneering", Skill.DUNGEONEERING.getName());
		assertEquals(Skill.values().length, rt4.PlayerSkillXpTable.ENABLED_SKILLS.length);
	}

	@Test
	public void everySkillHasAColour() {
		for (Skill skill : Skill.values()) {
			assertNotNull(skill.getName(), SkillColor.find(skill));
		}
		assertEquals(SkillColor.DUNGEONEERING, SkillColor.find(Skill.DUNGEONEERING));
	}
}
